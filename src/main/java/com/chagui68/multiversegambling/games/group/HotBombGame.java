package com.chagui68.multiversegambling.games.group;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.fair.FairnessService;
import com.chagui68.multiversegambling.game.AbstractGroupGame;
import com.chagui68.multiversegambling.game.GameCategory;
import com.chagui68.multiversegambling.game.GameMeta;
import com.chagui68.multiversegambling.util.Text;
import com.chagui68.multiversegambling.world.CasinoLayout;
import com.chagui68.multiversegambling.world.anim.ArenaStage;
import com.chagui68.multiversegambling.world.anim.BombShow;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * Hot bomb.
 *
 * <p>The bomb passes from hand to hand and blows up when you least expect it. Whoever
 * is holding it at that moment is out and their money feeds the pot, which goes to
 * the last one standing. The fuse is drawn with the provably fair generator, so
 * nobody can know in advance how long it will last.</p>
 *
 * <p>With the room gathered on its stage the bomb is passed by <b>hitting</b> another
 * player: hits land but do no damage, and the stage is closed for the whole round, so
 * nobody can run away with the bomb or walk in. Against the house a dealer walks the stage,
 * comes to hit the player when it holds the bomb and has to be hit back. Without a stage
 * (the text version) the bomb jumps by itself.</p>
 */
public final class HotBombGame extends AbstractGroupGame {

    public static final String ID = "hot-bomb";

    /** Where the room stands round the podium when the round is played by hitting. */
    private static final double RING = 6.0;
    /** Ticks a new holder has to keep the bomb before passing it on. */
    private static final int PASS_COOLDOWN = 10;
    /** Blocks the dealer walks per tick: a little faster than a sprinting player. */
    private static final double DEALER_SPEED = 0.32;
    /** How close the dealer has to be to hit. */
    private static final double DEALER_REACH = 1.8;

    private final Set<UUID> alive = new LinkedHashSet<>();
    private UUID holder;
    private int fuseTicks;
    /** Length the fuse was drawn with, to draw the burning one in proportion. */
    private int fuseTotal = 1;
    private int passTicks;
    /** Ticks since the bomb last changed hands. */
    private int sinceLastPass;
    /** Ticks the dealer waits with the bomb before going for the player. */
    private int dealerWait;
    /** Bomb painted on the arena, when there is one. */
    private BombShow show;
    /** The stage while the round is played by hitting, closed to everybody else. */
    private ArenaStage stage;

    public HotBombGame(MultiverseGamblingPlugin plugin) {
        super(plugin, GameMeta.builder(ID, "Hot Bomb", GameCategory.GROUP, Material.TNT)
                .desc("&7The bomb passes from hand to hand.",
                        "&7Whoever is holding it when it blows is out.",
                        "&7The last one standing takes the pot.")
                .players(2, 12)
                .build());
    }

    @Override
    protected boolean houseDuelAvailable() {
        return true;
    }

    /**
     * Against the house, the dealer takes the other chair: whoever holds the bomb when it
     * goes off loses, which is an even game, paid with the house edge.
     */
    @Override
    protected double houseDuelMultiplier(Player player) {
        return fairDuelMultiplier(0.5);
    }

    @Override
    protected void onRoundStart() {
        timer = 0;
        alive.clear();
        alive.addAll(pot.participants());
        if (houseDuelActive()) {
            alive.add(FairnessService.HOUSE);
        }
        holder = pickHolder(null);
        fuseTicks = rollFuse();
        passTicks = 20;
        sinceLastPass = 0;
        broadcastRoundHeader();
        broadcastPlain("group.hot-bomb.pot-line",
                "pot", plugin.economy().format(pot.total()), "players", alive.size());
        broadcastPlain("group.hot-bomb.starts-with", "player", playerName(holder));
        broadcastPlain("group.hot-bomb.fuse",
                "min", (int) plugin.config().hotBombMinSeconds(),
                "max", (int) plugin.config().hotBombMaxSeconds());
        soundAll(Sound.ENTITY_TNT_PRIMED, 0.8f, 1.0f);

        fuseTotal = Math.max(1, fuseTicks);
        boolean gathered = plugin.config().worldAnimationsTeleport();
        ArenaStage arena = gathered ? gatherArena(HotBombGame::ringSpot) : gatherArena();
        if (arena != null) {
            show = new BombShow(plugin, arena, Math.max(40, (int) (plugin.config().hotBombMaxSeconds() * 20)));
            show.start();
            if (gathered) {
                lock(arena);
            }
            show.holder(holderEntity(holder), playerName(holder));
        }
        if (isHouse(holder)) {
            dealerWait = rollDealerWait();
        }
    }

    /**
     * Closes the stage: the room plays by hitting, nobody else stands on it, and the house
     * of a duel comes in as a dealer.
     */
    private void lock(ArenaStage arena) {
        stage = arena;
        show.lockRing(CasinoLayout.STAGE_RADIUS);
        // Whoever was standing on the stage without playing is moved out of the way.
        for (Player player : arena.nearbyPlayers(CasinoLayout.STAGE_RADIUS + 1)) {
            if (!pot.contains(player.getUniqueId()) && insideStage(player.getLocation())) {
                player.teleport(arena.watcher(CasinoLayout.STAGE_RADIUS + 3));
                message(player, "group.hot-bomb.locked-out");
            }
        }
        if (houseDuelActive()) {
            Location home = ringSpot(arena, 1, 2);
            show.spawnDealer(home, Text.c("&6" + houseName()),
                    Text.c(plugin.messages().get("group.hot-bomb.dealer-title")));
        }
        broadcastPlain(houseDuelActive() ? "group.hot-bomb.hit-hint-house" : "group.hot-bomb.hit-hint");
    }

    /**
     * One of {@code total} places round the podium, facing it.
     */
    private static Location ringSpot(ArenaStage stage, int index, int total) {
        double angle = Math.PI / 4 + 2 * Math.PI * index / Math.max(1, total);
        double x = Math.sin(angle) * RING;
        double z = Math.cos(angle) * RING;
        Location spot = stage.local(x, 0, z);
        spot.setYaw(stage.frame().lookYaw(x, z, 0, 0));
        spot.setPitch(0.0f);
        return spot;
    }

    private int rollFuse() {
        double min = plugin.config().hotBombMinSeconds();
        double max = plugin.config().hotBombMaxSeconds();
        double seconds = min + plugin.fair().roll(FairnessService.HOUSE) * (max - min);
        return Math.max(20, (int) (seconds * 20));
    }

    /**
     * How long the dealer keeps the bomb before going for the player, drawn like any other
     * roll of the house so it can be audited: half a second to two seconds.
     */
    private int rollDealerWait() {
        return 10 + (int) (plugin.fair().roll(FairnessService.HOUSE) * 30);
    }

    private UUID pickHolder(UUID except) {
        List<UUID> candidates = new ArrayList<>();
        for (UUID id : alive) {
            if (except == null || !id.equals(except)) {
                candidates.add(id);
            }
        }
        if (candidates.isEmpty()) {
            return except;
        }
        // Picking the next holder is also a casino roll.
        return candidates.get(plugin.fair().rollInt(FairnessService.HOUSE, candidates.size()));
    }

    /** What the small bomb floats over: the player, or the dealer for the house. */
    private LivingEntity holderEntity(UUID id) {
        if (isHouse(id)) {
            return show == null ? null : show.dealer();
        }
        return online(id);
    }

    @Override
    protected void tickRound() {
        timer++;
        sinceLastPass++;
        if (alive.size() <= 1) {
            settle();
            return;
        }

        if (stage != null) {
            tickDealer();
        } else {
            passTicks--;
            if (passTicks <= 0) {
                passTicks = Math.max(8, 20 - timer / 100);
                passTo(pickHolder(holder));
            }
        }

        fuseTicks--;
        if (show != null) {
            show.burn(fuseTicks / (double) Math.max(1, fuseTotal));
        }
        if (timer % 10 == 0) {
            Player current = online(holder);
            if (current != null) {
                // Only the holder sees the constant reminder that they are carrying it.
                actionBarKey(current, stage != null ? "group.hot-bomb.carrying-hit" : "group.hot-bomb.carrying",
                        "pot", plugin.economy().format(pot.total()));
            }
        }
        if (fuseTicks <= 0) {
            // Provably fair roll: decides whether the fuse runs out on this tick.
            if (plugin.fair().roll(FairnessService.HOUSE) < 0.25) {
                explode();
            } else {
                fuseTicks = 4;
            }
        }
    }

    /**
     * The dealer of a duel: with the bomb it waits a moment, then walks up to the player and
     * hits them; without it, it goes back to its place and waits to be hit.
     */
    private void tickDealer() {
        if (!houseDuelActive() || show == null || show.dealer() == null) {
            return;
        }
        Player player = online(houseDuelPlayer());
        if (player == null) {
            return;
        }
        if (!isHouse(holder)) {
            show.walkDealer(ringSpot(stage, 1, 2), DEALER_SPEED * 0.6, 0.3);
            return;
        }
        if (dealerWait > 0) {
            dealerWait--;
            show.walkDealer(player.getLocation(), 0.0, 99);
            return;
        }
        if (show.walkDealer(player.getLocation(), DEALER_SPEED, DEALER_REACH)) {
            show.dealerHits(player);
            passTo(houseDuelPlayer());
        }
    }

    /**
     * A hit on the stage: the holder hits another player of the round, or the dealer, and
     * the bomb changes hands. Anything else is just a hit.
     */
    public void onHit(Player attacker, Entity victim) {
        if (phase != Phase.IN_GAME || stage == null || !attacker.getUniqueId().equals(holder)
                || sinceLastPass < PASS_COOLDOWN) {
            return;
        }
        UUID target = null;
        if (victim instanceof Player hit && alive.contains(hit.getUniqueId())) {
            target = hit.getUniqueId();
        } else if (show != null && show.dealer() != null && show.dealer().equals(victim)
                && alive.contains(FairnessService.HOUSE)) {
            target = FairnessService.HOUSE;
            show.dealerHurt();
        }
        if (target != null && !target.equals(holder)) {
            passTo(target);
        }
    }

    /** The bomb goes to somebody else, with the throw, the sound and the warning. */
    private void passTo(UUID next) {
        if (next == null || next.equals(holder)) {
            return;
        }
        UUID previous = holder;
        holder = next;
        sinceLastPass = 0;
        if (isHouse(next)) {
            dealerWait = rollDealerWait();
        }
        if (show != null) {
            show.holder(holderEntity(holder), playerName(holder));
        }
        Player previousPlayer = online(previous);
        if (previousPlayer != null) {
            previousPlayer.sendMessage(plugin.messages().componentPlainFor(previousPlayer,
                    "group.hot-bomb.passed", "player", playerName(holder)));
        }
        Player target = online(holder);
        if (target != null) {
            target.playSound(target.getLocation(), Sound.ENTITY_TNT_PRIMED, 0.9f, 1.4f);
            showTitle(target, "group.hot-bomb.you-have-it",
                    stage != null ? "group.hot-bomb.hit-quick" : "group.hot-bomb.pass-quick");
        }
    }

    private void explode() {
        UUID victim = holder;
        alive.remove(victim);
        if (show != null) {
            show.blast();
        }
        soundAll(Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.9f);
        Player victimPlayer = online(victim);
        if (victimPlayer != null) {
            showTitle(victimPlayer, "group.hot-bomb.boom-title", "group.hot-bomb.boom-subtitle");
        }
        broadcastPlain("group.hot-bomb.boom",
                "player", playerName(victim),
                "amount", plugin.economy().format(isHouse(victim)
                        ? pot.amountOf(houseDuelPlayer()) : pot.amountOf(victim)));
        broadcastPlain("group.hot-bomb.pot-now",
                "pot", plugin.economy().format(pot.total()), "alive", alive.size());

        if (alive.size() <= 1) {
            settle();
            return;
        }
        holder = pickHolder(victim);
        sinceLastPass = 0;
        if (isHouse(holder)) {
            dealerWait = rollDealerWait();
        }
        if (show != null) {
            show.holder(holderEntity(holder), playerName(holder));
        }
        fuseTicks = rollFuse();
        fuseTotal = Math.max(1, fuseTicks);
        passTicks = 20;
        broadcastPlain("group.hot-bomb.reappears", "player", playerName(holder));
    }

    private void settle() {
        if (houseDuelActive()) {
            UUID survivor = alive.isEmpty() ? FairnessService.HOUSE : alive.iterator().next();
            settleHouseDuel(isHouse(survivor) ? -1 : 1, houseDuelMultiplier(null));
            return;
        }
        if (alive.isEmpty()) {
            // Nobody survived: the pot stays with the house.
            broadcastPlain("group.hot-bomb.no-survivors");
            pot.burn();
            endRound();
            return;
        }
        UUID winner = alive.iterator().next();
        double total = pot.total();
        pot.payAllTo(winner);
        broadcastPlain("group.hot-bomb.banner");
        broadcastPlain("group.hot-bomb.winner",
                "player", playerName(winner), "pot", plugin.economy().format(total));
        soundAll(Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.1f);
        showTitle(online(winner), "group.hot-bomb.survived", "group.hot-bomb.survived-subtitle",
                "prize", plugin.economy().format(total));
        endRound();
    }

    @Override
    protected void onQuitDuringRound(UUID playerId) {
        alive.remove(playerId);
        if (playerId.equals(holder) && !alive.isEmpty()) {
            holder = pickHolder(playerId);
            sinceLastPass = 0;
            if (isHouse(holder)) {
                dealerWait = rollDealerWait();
            }
            if (show != null) {
                show.holder(holderEntity(holder), playerName(holder));
            }
        }
    }

    @Override
    protected void onRoundEnd() {
        if (show != null) {
            show.lockRing(-1);
            show.settle();
            show = null;
        }
        stage = null;
        alive.clear();
        holder = null;
        fuseTicks = 0;
        fuseTotal = 1;
        passTicks = 0;
        sinceLastPass = 0;
        dealerWait = 0;
    }

    // ------------------------------------------------------------- closed stage

    /** True while a round is played on the stage and the stage is closed. */
    public boolean stageClosed() {
        return stage != null && phase == Phase.IN_GAME;
    }

    /** True for a player of the running round on a closed stage: their hits do no damage. */
    public boolean playsOnStage(UUID playerId) {
        return stageClosed() && pot.contains(playerId);
    }

    /** True for a spot on the closed stage. */
    public boolean insideStage(Location location) {
        if (stage == null || location.getWorld() != stage.world()) {
            return false;
        }
        Location middle = stage.center();
        double dx = location.getX() - middle.getX();
        double dz = location.getZ() - middle.getZ();
        return dx * dx + dz * dz <= (double) CasinoLayout.STAGE_RADIUS * CasinoLayout.STAGE_RADIUS;
    }
}
