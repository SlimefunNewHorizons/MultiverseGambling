package com.chagui68.multiversegambling.games.group;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.engine.HorseOdds;
import com.chagui68.multiversegambling.engine.HorseOdds.Runner;
import com.chagui68.multiversegambling.engine.Rng;
import com.chagui68.multiversegambling.engine.WeightedTable;
import com.chagui68.multiversegambling.fair.FairnessService;
import com.chagui68.multiversegambling.game.AbstractGroupGame;
import com.chagui68.multiversegambling.game.GameCategory;
import com.chagui68.multiversegambling.game.GameMeta;
import com.chagui68.multiversegambling.util.Text;
import com.chagui68.multiversegambling.world.anim.ArenaStage;
import com.chagui68.multiversegambling.world.anim.RaceShow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Horse race.
 *
 * <p>Every horse gets a hidden strength that produces both the published odds and the
 * real winner. The winner is drawn with the provably fair generator weighted by that
 * strength, so the payout of each horse is always {@code (1 - edge) / probability}
 * and backing any of them is worth the same.</p>
 */
public final class HorseRaceGame extends AbstractGroupGame {

    /** Colour of the runner of each lane drawn on the arena. */
    private static final Material[] LANE_COLOURS = {
            Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE,
            Material.LIME_CONCRETE, Material.MAGENTA_CONCRETE, Material.CYAN_CONCRETE,
            Material.ORANGE_CONCRETE, Material.PURPLE_CONCRETE
    };

    private final Map<UUID, Integer> picks = new LinkedHashMap<>();
    private List<Runner> field = List.of();
    private double[][] race = new double[0][];
    private int winner = -1;
    private int step;
    /** Position of the leader at the end of the race, to normalise the track. */
    private double finishLine = 1.0;
    /** Track painted on the arena, when there is one. */
    private RaceShow show;

    public HorseRaceGame(MultiverseGamblingPlugin plugin) {
        super(plugin, GameMeta.builder("race", "Horse Race", GameCategory.GROUP, Material.SADDLE)
                .desc("&7Eight horses with their own odds.",
                        "&7Betting on the favourite pays little;",
                        "&7on the outsider, a lot.")
                .players(2, 24)
                .build());
    }

    @Override
    protected void onBetPlaced(Player player, double amount) {
        ensureField();
        picks.putIfAbsent(player.getUniqueId(), Rng.intBetween(0, field.size() - 1));
        sendHorseChooser(player.getUniqueId());
    }

    /**
     * The field of the next race is drawn when the room opens, so everybody sees the odds
     * of every horse before picking one. Only the winner is drawn when the race starts.
     */
    private void ensureField() {
        if (field.isEmpty()) {
            field = HorseOdds.field(plugin.config().horseRaceRunners(), plugin.config().houseEdge());
        }
    }

    private void sendHorseChooser(UUID playerId) {
        int runners = plugin.config().horseRaceRunners();
        Player player = online(playerId);
        if (player == null) {
            return;
        }
        ensureField();
        for (int i = 0; i < runners && i < field.size(); i++) {
            int horse = i + 1;
            player.sendMessage(plugin.messages().componentPlainFor(player,
                            "group.race.horse-button", "horse", horse)
                    .append(chatButton(
                            plugin.messages().forSender(player, "group.race.ticket", "horse", horse)
                                    + " &7" + Text.multiplier(field.get(i).odds()),
                            "horse " + horse,
                            plugin.messages().forSender(player, "group.race.bet-horse", "horse", horse))));
        }
    }

    @Override
    protected boolean houseDuelAvailable() {
        return true;
    }

    /**
     * The race already pays fixed odds set by the house, so against the house it is the
     * same race with a single bettor: the horse picked pays its own odds.
     */
    @Override
    protected double houseDuelMultiplier(Player player) {
        Integer horse = player == null ? null : picks.get(player.getUniqueId());
        ensureField();
        return horse == null || horse < 0 || horse >= field.size() ? 1.0 : field.get(horse).odds();
    }

    @Override
    protected boolean houseDuelNeedsChoice() {
        return true;
    }

    @Override
    protected void onRoundStart() {
        picks.keySet().retainAll(pot.participants());
        ensureField();
        winner = drawWinner();
        race = buildRace();
        step = 0;
        timer = 0;

        broadcastRoundHeader();
        broadcastPlainFor(viewer -> {
            StringBuilder list = new StringBuilder();
            for (int i = 0; i < field.size(); i++) {
                if (list.length() > 0) {
                    list.append(" &8| ");
                }
                list.append(plugin.messages().forSender(viewer, "group.race.odds-entry",
                        "horse", i + 1,
                        "multiplier", Text.multiplier(field.get(i).odds())));
            }
            return new Object[]{"list", list.toString()};
        }, "group.race.odds");
        broadcastPlain("panel.common.pot", "pot", plugin.economy().format(pot.total()));

        // Whoever did not pick a horse gets their money back.
        for (UUID id : pot.participants()) {
            if (!picks.containsKey(id)) {
                pot.remove(id);
                tellKeyed(id, "group.race.refunded");
            }
        }
        if (pot.size() < minPlayers() && !(houseDuelActive() && pot.size() == 1)) {
            endRound();
            return;
        }
        broadcastPlain("group.race.starting");
        soundAll(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.0f);

        int steps = plugin.config().horseRaceSteps();
        finishLine = 1.0;
        for (int i = 0; i < field.size(); i++) {
            finishLine = Math.max(finishLine, race[i][steps - 1]);
        }
        ArenaStage stage = gatherArena();
        if (stage != null) {
            show = new RaceShow(plugin, stage, laneColours(field.size()), steps * 3 + 5);
            show.start();
        }
    }

    /** One colour per lane, cycled when more horses than colours are registered. */
    private static List<Material> laneColours(int lanes) {
        List<Material> colours = new ArrayList<>(lanes);
        for (int lane = 0; lane < lanes; lane++) {
            colours.add(LANE_COLOURS[lane % LANE_COLOURS.length]);
        }
        return colours;
    }

    private int drawWinner() {
        WeightedTable<Integer> draw = new WeightedTable<>();
        for (Runner runner : field) {
            draw.add(runner.index(), runner.strength());
        }
        return draw.roll(plugin.fair().roll(FairnessService.HOUSE));
    }

    /**
     * Builds the whole race at once and makes sure the drawn horse is the winner.
     */
    private double[][] buildRace() {
        int runners = field.size();
        int steps = plugin.config().horseRaceSteps();
        double[][] positions = new double[runners][steps];
        for (int i = 0; i < runners; i++) {
            double position = 0;
            for (int s = 0; s < steps; s++) {
                position += field.get(i).strength() * (0.5 + Rng.next());
                positions[i][s] = position;
            }
        }
        double best = 0;
        for (int i = 0; i < runners; i++) {
            best = Math.max(best, positions[i][steps - 1]);
        }
        double winnerTotal = positions[winner][steps - 1];
        if (winnerTotal < best && winnerTotal > 0) {
            double boost = best * 1.08 / winnerTotal;
            for (int s = 0; s < steps; s++) {
                double progress = (s + 1.0) / steps;
                positions[winner][s] *= 1 + (boost - 1) * progress * progress;
            }
        }
        return positions;
    }

    @Override
    protected void tickRound() {
        timer++;
        int steps = plugin.config().horseRaceSteps();
        int currentStep = Math.min(steps - 1, timer / 3);
        if (currentStep != step) {
            step = currentStep;
            if (show != null) {
                double[] ratios = new double[field.size()];
                for (int i = 0; i < ratios.length; i++) {
                    ratios[i] = finishLine <= 0 ? 0 : race[i][step] / finishLine;
                }
                show.progress(ratios);
            }
            if (timer % 6 == 0) {
                soundAll(Sound.BLOCK_NOTE_BLOCK_HAT, 0.4f, 1.0f + (float) step / steps);
            }
        }
        if (timer % 5 == 0) {
            actionBarAllKey("group.race.bar", "leaders", leaderBoard());
        }
        if (timer >= steps * 3 + 5) {
            resolve();
        }
    }

    private String leaderBoard() {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < field.size(); i++) {
            order.add(i);
        }
        order.sort((a, b) -> Double.compare(race[b][step], race[a][step]));
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < Math.min(3, order.size()); i++) {
            builder.append("[").append(order.get(i) + 1).append("] ");
        }
        return builder.toString();
    }

    private void resolve() {
        if (show != null) {
            show.finish(winner);
            show.settle();
            show = null;
        }
        double[] odds = new double[field.size()];
        for (Runner runner : field) {
            odds[runner.index()] = runner.odds();
        }
        Map<UUID, Integer> bets = new LinkedHashMap<>(picks);
        double total = pot.total();

        pot.payoutByMultiplier(id -> {
            Integer horse = bets.get(id);
            return horse != null && horse == winner ? odds[horse] : 0;
        });

        broadcastPlain("group.race.banner");
        broadcastPlain("group.race.winner",
                "horse", winner + 1, "multiplier", Text.multiplier(odds[winner]));
        for (Map.Entry<UUID, Integer> entry : bets.entrySet()) {
            boolean won = entry.getValue() == winner;
            tellKeyed(entry.getKey(), won ? "group.race.you-won" : "group.race.you-lost",
                    "horse", won ? winner + 1 : entry.getValue() + 1,
                    "multiplier", Text.multiplier(odds[winner]));
        }
        broadcastPlain("group.race.paid", "pot", plugin.economy().format(total));
        soundAll(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.0f, 1.2f);
        for (Map.Entry<UUID, Integer> entry : bets.entrySet()) {
            if (entry.getValue() == winner) {
                showTitle(online(entry.getKey()), "group.race.title", "group.race.title-subtitle",
                        "horse", winner + 1);
            }
        }
        endRound();
    }

    /**
     * True once the race has started and the winner has been drawn, so horse picks
     * can no longer be changed.
     */
    static boolean isPickLocked(Phase phase, int winner) {
        return phase == Phase.IN_GAME || winner >= 0;
    }

    /**
     * Validates and records a player's horse pick before the race starts.
     *
     * @return {@code null} when the pick succeeded, or the language key explaining why it was refused
     */
    static String applyPick(Map<UUID, Integer> picks, UUID playerId, boolean inPot,
                            Phase phase, int winner, int runners, int horse) {
        if (!inPot) {
            return "group.not-betting-this-round";
        }
        if (isPickLocked(phase, winner)) {
            return "group.race.already-started";
        }
        if (horse < 0 || horse >= runners) {
            return "group.invalid-horse";
        }
        picks.put(playerId, horse);
        return null;
    }

    private static int parseHorseIndex(String raw) {
        try {
            return Integer.parseInt(raw) - 1;
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    @Override
    public void handleAction(Player player, String action, String[] args) {
        if ("horse".equals(action) && args.length > 0) {
            boolean inPot = pot.contains(player.getUniqueId());
            if (inPot && !isPickLocked(phase, winner)) {
                ensureField();
            }
            int horse = parseHorseIndex(args[0]);
            String refusal = applyPick(picks, player.getUniqueId(), inPot,
                    phase, winner, field.size(), horse);
            if (refusal != null) {
                message(player, refusal);
                return;
            }
            tellKeyed(player.getUniqueId(), "group.race.picked", "horse", horse + 1);
            broadcastPlain("group.race.goes-with",
                    "player", player.getName(), "horse", horse + 1);
            houseChoiceMade(player);
            return;
        }
        super.handleAction(player, action, args);
    }

    @Override
    protected void onRoundEnd() {
        if (show != null) {
            show.cancel();
            show = null;
        }
        picks.clear();
        field = List.of();
        race = new double[0][];
        winner = -1;
        step = 0;
        finishLine = 1.0;
    }
}
