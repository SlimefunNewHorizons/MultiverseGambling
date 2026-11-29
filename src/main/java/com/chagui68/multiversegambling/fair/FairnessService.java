package com.chagui68.multiversegambling.fair;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.engine.ProvablyFair;
import com.chagui68.multiversegambling.util.JsonStore;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Provably fair randomness of the casino.
 *
 * <p>A secret is generated and only its hash is published. Every roll is derived from
 * that secret plus the player seed and a counter (the nonce), and the last rolls of every
 * player are kept with their nonce. When the secret rotates (every
 * {@code fairness.rotate-every-hours}, with {@code /mvgam verify rotate} or on a restart)
 * it is revealed, and then anybody can recompute their rolls and check that the house did
 * not touch them.</p>
 */
public final class FairnessService {

    /**
     * The identity of the casino when a roll does not belong to a specific player: bomb
     * turns, races, draws. Having a fixed UUID keeps the audit of a group round
     * reproducible.
     */
    public static final UUID HOUSE = new UUID(0L, 0L);

    /** Rolls kept per player for {@code /mvgam verify history}. */
    private static final int HISTORY = 10;
    /** Revealed secrets kept for players to look up. */
    private static final int REVEALED = 10;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    /** One roll of a player, enough to recompute it once the secret is revealed. */
    public static final class Roll {
        public long nonce;
        public int count;
        public String client;
        public String hash;
        public double value;
        public long time;
    }

    /** A secret that is no longer in use, with the hash that was published for it. */
    public static final class Revealed {
        public String hash;
        public String seed;
        public long rotated;
        public long rolls;
    }

    /** What fairness.json holds. */
    private static final class State {
        Map<String, String> clientSeeds = new HashMap<>();
        String serverSeed;
        long nonce;
        long since;
        List<Revealed> revealed = new ArrayList<>();
        Map<String, List<Roll>> history = new HashMap<>();
    }

    private final MultiverseGamblingPlugin plugin;
    private final File file;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Map<UUID, String> clientSeeds = new HashMap<>();
    private final Map<UUID, LinkedList<Roll>> history = new HashMap<>();
    private final LinkedList<Revealed> revealed = new LinkedList<>();

    private String serverSeed;
    private long nonce;
    private long since;

    public FairnessService(MultiverseGamblingPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "fairness.json");
        load();
        // The secret of the last run is revealed now: its rolls can all be checked.
        rotateServerSeed();
    }

    public boolean enabled() {
        return plugin.config().provablyFairEnabled();
    }

    /**
     * Reveals the secret in use and starts a new one.
     */
    public void rotateServerSeed() {
        if (serverSeed != null) {
            Revealed old = new Revealed();
            old.hash = ProvablyFair.sha256(serverSeed);
            old.seed = serverSeed;
            old.rotated = System.currentTimeMillis();
            old.rolls = nonce;
            revealed.addFirst(old);
            while (revealed.size() > REVEALED) {
                revealed.removeLast();
            }
        }
        serverSeed = ProvablyFair.randomSeed();
        nonce = 0;
        since = System.currentTimeMillis();
        save();
    }

    /**
     * Rotates when the secret has been in use for {@code fairness.rotate-every-hours}.
     *
     * @return true when it rotated
     */
    public boolean rotateIfDue() {
        int hours = plugin.config().fairnessRotateHours();
        if (hours <= 0 || System.currentTimeMillis() - since < hours * 3_600_000L) {
            return false;
        }
        rotateServerSeed();
        return true;
    }

    public String serverSeedHash() {
        return ProvablyFair.sha256(serverSeed);
    }

    /** The last secret revealed, or {@code null} when none has been yet. */
    public Revealed lastRevealed() {
        return revealed.peekFirst();
    }

    public String clientSeed(UUID playerId) {
        return clientSeeds.computeIfAbsent(playerId, id -> ProvablyFair.randomClientSeed());
    }

    public void setClientSeed(Player player, String seed) {
        String clean = seed == null ? "" : seed.replaceAll("[^\\x20-\\x7E]", "").trim();
        if (clean.isEmpty()) {
            clientSeeds.put(player.getUniqueId(), ProvablyFair.randomClientSeed());
        } else {
            clientSeeds.put(player.getUniqueId(), clean.length() > 64 ? clean.substring(0, 64) : clean);
        }
        saveAsync();
    }

    public long nextNonce() {
        return nonce++;
    }

    /**
     * Next uniform roll in [0,1) attributed to the player.
     */
    public double roll(UUID playerId) {
        if (!enabled()) {
            return Math.random();
        }
        long used = nextNonce();
        double value = ProvablyFair.roll(serverSeed, clientSeed(playerId), used, 0);
        remember(playerId, used, 1, value);
        return value;
    }

    public double[] rolls(UUID playerId, int count) {
        if (!enabled()) {
            double[] out = new double[count];
            for (int i = 0; i < count; i++) {
                out[i] = Math.random();
            }
            return out;
        }
        long used = nextNonce();
        double[] out = ProvablyFair.rollMany(serverSeed, clientSeed(playerId), used, count);
        remember(playerId, used, count, count > 0 ? out[0] : 0);
        return out;
    }

    public int rollInt(UUID playerId, int bound) {
        if (!enabled()) {
            return java.util.concurrent.ThreadLocalRandom.current().nextInt(bound);
        }
        long used = nextNonce();
        int value = ProvablyFair.rollInt(serverSeed, clientSeed(playerId), used, 0, bound);
        remember(playerId, used, 1, ProvablyFair.roll(serverSeed, clientSeed(playerId), used, 0));
        return value;
    }

    private void remember(UUID playerId, long used, int count, double value) {
        Roll roll = new Roll();
        roll.nonce = used;
        roll.count = count;
        roll.client = clientSeed(playerId);
        roll.hash = serverSeedHash();
        roll.value = value;
        roll.time = System.currentTimeMillis();
        LinkedList<Roll> rolls = history.computeIfAbsent(playerId, id -> new LinkedList<>());
        rolls.addFirst(roll);
        while (rolls.size() > HISTORY) {
            rolls.removeLast();
        }
    }

    /** The last rolls of a player (or of the house), newest first. */
    public List<Roll> history(UUID playerId) {
        return new ArrayList<>(history.getOrDefault(playerId, new LinkedList<>()));
    }

    public List<Revealed> revealed() {
        return new ArrayList<>(revealed);
    }

    /**
     * Audit block for /mvgam verify and the menu, in the language of the reader.
     */
    public List<String> auditLines(CommandSender viewer, UUID playerId) {
        var messages = plugin.messages();
        List<String> lines = new ArrayList<>();
        lines.add(messages.forSender(viewer, "fairness.audit.current", "hash", serverSeedHash()));
        Revealed last = lastRevealed();
        if (last == null) {
            lines.add(messages.forSender(viewer, "fairness.audit.previous",
                    "seed", messages.forSender(viewer, "fairness.audit.none")));
        } else {
            lines.add(messages.forSender(viewer, "fairness.audit.previous", "seed", last.seed));
            lines.add(messages.forSender(viewer, "fairness.audit.previous-hash", "hash", last.hash));
        }
        lines.add(messages.forSender(viewer, "fairness.audit.client", "seed", clientSeed(playerId)));
        lines.add(messages.forSender(viewer, "fairness.audit.nonce", "nonce", nonce));
        return lines;
    }

    /** Short time of a roll or a rotation, for the history lines. */
    public static String time(long millis) {
        return TIME.format(Instant.ofEpochMilli(millis));
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        JsonObject raw = JsonStore.read(plugin.getLogger(), file, gson, JsonObject.class);
        if (raw == null) {
            return;
        }
        if (!raw.has("clientSeeds")) {
            // Older files were a plain uuid -> client seed map.
            raw.entrySet().forEach(entry -> {
                JsonElement value = entry.getValue();
                if (value != null && value.isJsonPrimitive()) {
                    putSeed(entry.getKey(), value.getAsString());
                }
            });
            return;
        }
        State state = gson.fromJson(raw, State.class);
        if (state.clientSeeds != null) {
            state.clientSeeds.forEach(this::putSeed);
        }
        serverSeed = state.serverSeed;
        nonce = state.nonce;
        since = state.since;
        if (state.revealed != null) {
            revealed.addAll(state.revealed);
        }
        if (state.history != null) {
            state.history.forEach((key, rolls) -> {
                try {
                    if (rolls != null) {
                        history.put(UUID.fromString(key), new LinkedList<>(rolls));
                    }
                } catch (IllegalArgumentException ignored) {
                    // Corrupt entry: ignored without breaking the load.
                }
            });
        }
    }

    private void putSeed(String key, String value) {
        if (value == null) {
            return;
        }
        try {
            clientSeeds.put(UUID.fromString(key), value);
        } catch (IllegalArgumentException ignored) {
            // Corrupt entry: ignored without breaking the load.
        }
    }

    public void save() {
        snapshot().run();
    }

    public void saveAsync() {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, snapshot());
    }

    /** Rendered on the main thread, the only one that rolls or changes the seeds. */
    private Runnable snapshot() {
        State state = new State();
        clientSeeds.forEach((id, seed) -> state.clientSeeds.put(id.toString(), seed));
        state.serverSeed = serverSeed;
        state.nonce = nonce;
        state.since = since;
        state.revealed = new ArrayList<>(revealed);
        history.forEach((id, rolls) -> state.history.put(id.toString(), new ArrayList<>(rolls)));
        return JsonStore.prepare(plugin.getLogger(), file, gson.toJson(state));
    }

    /** Formats a roll value the way the history shows it. */
    public static String value(double roll) {
        return String.format(Locale.ROOT, "%.8f", roll);
    }
}
