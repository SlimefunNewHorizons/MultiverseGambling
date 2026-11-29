package com.chagui68.multiversegambling.games.solo;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.engine.MinesTable;
import com.chagui68.multiversegambling.economy.Wager;
import com.chagui68.multiversegambling.game.AbstractSoloGame;
import com.chagui68.multiversegambling.game.BoardGame;
import com.chagui68.multiversegambling.game.GameCategory;
import com.chagui68.multiversegambling.game.GameMeta;
import com.chagui68.multiversegambling.gui.Gui;
import com.chagui68.multiversegambling.util.Items;
import com.chagui68.multiversegambling.util.Text;
import com.chagui68.multiversegambling.world.anim.ArenaStage;
import com.chagui68.multiversegambling.world.board.ArenaBoard;
import com.chagui68.multiversegambling.world.board.BoardGrid;
import com.chagui68.multiversegambling.world.board.BoardStyle;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Mines: reveal safe tiles to raise the multiplier.
 *
 * <p>The mines are placed with a provably fair shuffle and the multiplier is the exact
 * inverse of the chance of surviving, so no number of mines is better than another
 * for the player.</p>
 */
public final class MinesGame extends AbstractSoloGame implements BoardGame {

    public MinesGame(MultiverseGamblingPlugin plugin) {
        super(plugin, GameMeta.builder("mines", "Mines", GameCategory.SOLO, Material.STONE_BUTTON)
                .desc("&7Reveal safe tiles and cash out",
                        "&7whenever you want. The more bombs,",
                        "&7the more every safe pick pays.")
                .build());
    }

    int tiles() {
        return plugin.config().minesTiles();
    }

    int minMines() {
        return 1;
    }

    int maxMines() {
        return Math.min(plugin.config().minesMaxMines(), tiles() - 1);
    }

    double houseEdge() {
        return plugin.config().houseEdge();
    }

    @Override
    public BoardGrid boardGrid() {
        int columns = Math.min(5, tiles());
        return BoardGrid.centered(columns, (int) Math.ceil(tiles() / (double) columns));
    }

    @Override
    public int boardCells() {
        return tiles();
    }

    @Override
    public Material boardTile() {
        return Material.LIGHT_GRAY_CONCRETE;
    }

    @Override
    protected void start(Player player, double bet) {
        Wager wager = stake(player, bet);
        if (wager == null) {
            return;
        }
        MinesGui gui = new MinesGui(plugin, player, this, wager,
                Math.min(maxMines(), Math.max(minMines(), plugin.config().minesDefaultMines())));
        ArenaStage stage = boardStageFor(player);
        if (stage != null) {
            MinesBoard board = new MinesBoard(gui, stage);
            gui.attach(board);
            if (board.open()) {
                board.bring(player);
                gui.showOnArena();
                return;
            }
            gui.attach(null);
        }
        gui.show();
    }

    private final class MinesGui extends Gui {

        /** Ticks each step of a tile turning over lasts in the menu. */
        private static final int FLIP_TICKS = 2;

        private final MinesGame game;
        private final Wager wager;
        private final Set<Integer> mines = new LinkedHashSet<>();
        private final Set<Integer> revealed = new LinkedHashSet<>();
        /** Arena board the round is painted on, or null when it uses this menu. */
        private MinesBoard board;
        private int minesCount;
        private boolean placed;
        private boolean resolved;
        /** Mine the player stepped on, or -1. */
        private int hit = -1;
        private boolean cashed;
        /** Clock of the menu animations. */
        private int ticks;
        /** Tick each tile started turning over, by tile. */
        private final java.util.Map<Integer, Integer> turning = new java.util.HashMap<>();
        /** Tick the round ended, for the finale, or -1. */
        private int endedAt = -1;

        MinesGui(MultiverseGamblingPlugin plugin, Player player, MinesGame game, Wager wager, int minesCount) {
            super(plugin, player, 6, plugin.messages().forSender(player, "panel.mines.title"));
            this.game = game;
            this.wager = wager;
            this.minesCount = minesCount;
        }

        private int tiles() {
            return game.tiles();
        }

        private double multiplier() {
            return MinesTable.multiplier(tiles(), minesCount, revealed.size(), game.houseEdge());
        }

        /** Chance that the next tile is a mine. */
        private double risk() {
            int hidden = tiles() - revealed.size();
            return hidden <= 0 ? 0 : minesCount / (double) hidden;
        }

        /**
         * Places the mines with the provably fair shuffle of the casino.
         */
        private void placeMines() {
            if (placed) {
                return;
            }
            placed = true;
            double[] rolls = plugin.fair().rolls(player().getUniqueId(), tiles());
            List<Integer> order = new ArrayList<>(tiles());
            for (int i = 0; i < tiles(); i++) {
                order.add(i);
            }
            // Sorted by the provably fair roll, so the position of every mine is auditable.
            order.sort((a, b) -> Double.compare(rolls[a], rolls[b]));
            for (int i = 0; i < Math.min(minesCount, order.size()); i++) {
                mines.add(order.get(i));
            }
        }

        /**
         * 5x5 grid inside the six rows of the menu.
         */
        private int slotOf(int index) {
            // Five columns in the middle of the menu, rows 0 to 4: the bottom row is left to
            // the buttons, so no control ever covers a tile.
            return (index / 5) * 9 + 2 + (index % 5);
        }

        /**
         * The menu: the tiles in the middle, framed in the colour of the risk of the next
         * pick; on the left the ladder of what the next tiles pay; on the right the bet and
         * the mine counter; the cashier at the bottom.
         */
        @Override
        protected void render() {
            if (board != null) {
                board.paint();
                return;
            }
            clearActions();
            ItemStack dark = Items.of(Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
            fill(dark);
            // The frame of the tiles: the risk of the next pick, red for a moment after a
            // mine and gold after cashing out.
            Material edge = BoardStyle.Risk.of(risk()).pane();
            if (resolved && endedAt >= 0) {
                boolean blink = (ticks - endedAt) / 3 % 2 == 0 && ticks - endedAt < 18;
                edge = cashed ? (blink ? Material.YELLOW_STAINED_GLASS_PANE : Material.ORANGE_STAINED_GLASS_PANE)
                        : (blink ? Material.RED_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE);
            }
            ItemStack edgeItem = Items.of(edge).name(label(player(), "panel.mines.risk",
                    "chance", BoardStyle.Risk.of(risk()).colour() + Text.percent(risk()))).build();
            for (int row = 0; row < 5; row++) {
                set(row * 9 + 1, edgeItem);
                set(row * 9 + 7, edgeItem);
            }

            boolean canRevealMore = revealed.size() < tiles() - minesCount;
            double next = canRevealMore
                    ? MinesTable.multiplier(tiles(), minesCount, revealed.size() + 1, game.houseEdge())
                    : 0;
            double current = revealed.isEmpty() ? 0 : multiplier();

            ladder();

            set(8, Items.of(Material.GOLD_INGOT)
                    .name(label(player(), "panel.common.bet",
                            "bet", plugin.economy().format(wager.amount())))
                    .lore(
                            label(player(), "panel.mines.info",
                                    "count", minesCount, "tiles", tiles()),
                            label(player(), "panel.mines.revealed", "count", revealed.size()),
                            current > 0
                                    ? label(player(), "panel.mines.current",
                                    "multiplier", Text.multiplier(current))
                                    : label(player(), "panel.mines.nothing-revealed"),
                            label(player(), "panel.mines.next",
                                    "multiplier", Text.multiplier(next)),
                            label(player(), "panel.mines.risk",
                                    "chance", BoardStyle.Risk.of(risk()).colour() + Text.percent(risk())),
                            "",
                            placed
                                    ? label(player(), "panel.mines.placed", "count", mines.size())
                                    : label(player(), "panel.mines.not-placed"))
                    .glow(true)
                    .build());

            List<Integer> order = new ArrayList<>(revealed);
            for (int index = 0; index < tiles() && index < 25; index++) {
                final int cell = index;
                set(slotOf(index), tile(index, order, next), resolved || revealed.contains(index) ? null : e -> reveal(cell));
            }

            // Mine controls, only before the round starts.
            if (!placed && !resolved) {
                set(17, Items.of(Material.RED_DYE)
                        .name(label(player(), "panel.mines.remove"))
                        .lore(label(player(), "panel.mines.count", "count", minesCount))
                        .build(), e -> adjustMines(-1));
                set(26, Items.of(Material.TNT)
                        .name(label(player(), "panel.mines.count", "count", minesCount))
                        .amount(Math.max(1, Math.min(64, minesCount)))
                        .build());
                set(35, Items.of(Material.LIME_DYE)
                        .name(label(player(), "panel.mines.add"))
                        .lore(label(player(), "panel.mines.count", "count", minesCount))
                        .build(), e -> adjustMines(1));
            }

            if (!resolved) {
                // The cashier grows with the prize: gold, then diamond past 2x.
                Material cashier = revealed.isEmpty() ? Material.CLOCK
                        : current >= 2.0 ? Material.DIAMOND_BLOCK : Material.GOLD_BLOCK;
                set(49, Items.of(cashier)
                        .name(revealed.isEmpty()
                                ? label(player(), "panel.mines.start")
                                : label(player(), "panel.mines.cash-out",
                                "multiplier", Text.multiplier(current)))
                        .lore(revealed.isEmpty()
                                ? label(player(), "panel.mines.start-lore")
                                : label(player(), "panel.mines.cash-out-lore",
                                "prize", plugin.economy().format(wager.amount() * current)))
                        .glow(!revealed.isEmpty())
                        .build(), e -> cashOut());
            }

            set(53, Items.of(Material.BARRIER)
                    .name(label(player(), "panel.common.close"))
                    .lore(resolved ? label(player(), "panel.mines.close-lore-done")
                            : label(player(), "panel.mines.close-lore-live"))
                    .build(), e -> close());
        }

        /**
         * One tile of the menu as it looks right now, turning over included.
         */
        private ItemStack tile(int index, List<Integer> order, double next) {
            Integer started = turning.get(index);
            int frame = started == null ? 99 : (ticks - started) / FLIP_TICKS;
            if (revealed.contains(index)) {
                if (frame == 0) {
                    return Items.of(Material.WHITE_STAINED_GLASS_PANE).name(" ").build();
                }
                if (frame == 1) {
                    return Items.of(Material.LIME_CONCRETE).name(" ").build();
                }
                boolean gold = cashed && wave(order.indexOf(index));
                // The amount is the order the tile was found in: the path reads at a glance.
                return Items.of(gold ? Material.GOLD_INGOT : Material.EMERALD)
                        .name(label(player(), "panel.mines.safe"))
                        .lore(label(player(), "panel.mines.safe-lore",
                                "multiplier", Text.multiplier(multiplier())))
                        .amount(Math.max(1, Math.min(64, order.indexOf(index) + 1)))
                        .glow(!resolved && order.indexOf(index) == order.size() - 1)
                        .build();
            }
            if (index == hit) {
                return Items.of(frame == 0 ? Material.WHITE_STAINED_GLASS_PANE : Material.FIRE_CHARGE)
                        .name(label(player(), "panel.mines.bomb"))
                        .lore(label(player(), "panel.mines.bomb-lore"))
                        .glow(true)
                        .build();
            }
            if (resolved && mines.contains(index) && chainShows(index)) {
                return Items.of(Material.TNT)
                        .name(label(player(), "panel.mines.bomb"))
                        .lore(label(player(), "panel.mines.bomb-lore"))
                        .build();
            }
            if (resolved && placed && !mines.contains(index) && chainDone()) {
                // The tiles that were safe, shown dim once the mines are out.
                return Items.of(Material.LIME_STAINED_GLASS_PANE)
                        .name(label(player(), "panel.mines.safe")).build();
            }
            if (resolved) {
                return Items.of(BoardStyle.checker(index, 5, Material.LIGHT_GRAY_CONCRETE, Material.LIGHT_GRAY_CONCRETE_POWDER))
                        .name(label(player(), "panel.mines.closed")).build();
            }
            return Items.of(BoardStyle.checker(index, 5, Material.LIGHT_GRAY_CONCRETE, Material.LIGHT_GRAY_CONCRETE_POWDER))
                    .name(label(player(), "panel.mines.tile", "number", index + 1))
                    .lore(label(player(), "panel.mines.click-reveal"),
                            label(player(), "panel.mines.reveal-pays",
                                    "multiplier", Text.multiplier(next)))
                    .build();
        }

        /** Mines shown so far by the chain that uncovers them after the round. */
        private boolean chainShows(int index) {
            List<Integer> chain = new ArrayList<>(mines);
            chain.remove(Integer.valueOf(hit));
            int shown = endedAt < 0 ? chain.size() : Math.max(0, (ticks - endedAt - 4) / 2 + 1);
            return chain.indexOf(index) < shown;
        }

        private boolean chainDone() {
            return endedAt < 0 || ticks - endedAt >= 4 + 2 * mines.size();
        }

        /** True once the gold wave of a cash out reached the tile found in that order. */
        private boolean wave(int position) {
            return endedAt < 0 || ticks - endedAt >= position * 2;
        }

        /**
         * The ladder on the left: what the next five safe tiles pay, the next one at the
         * bottom, brightest.
         */
        private void ladder() {
            int safe = tiles() - minesCount;
            for (int rung = 0; rung < 5; rung++) {
                int step = revealed.size() + 1 + rung;
                int slot = (4 - rung) * 9;
                if (step > safe || resolved) {
                    set(slot, Items.of(Material.GRAY_STAINED_GLASS_PANE).name(" ").build());
                    continue;
                }
                double pays = MinesTable.multiplier(tiles(), minesCount, step, game.houseEdge());
                set(slot, Items.of(rung == 0 ? Material.GOLD_INGOT : Material.GOLD_NUGGET)
                        .name(label(player(), rung == 0 ? "panel.mines.ladder-next" : "panel.mines.ladder",
                                "multiplier", Text.multiplier(pays)))
                        .lore(label(player(), "panel.mines.ladder-lore", "step", step,
                                "prize", plugin.economy().format(wager.amount() * pays)))
                        .amount(Math.max(1, Math.min(64, step)))
                        .glow(rung == 0)
                        .build());
            }
        }

        /**
         * Hands the round over to the arena board, or takes it back when the board
         * could not be taken.
         */
        private void attach(MinesBoard arenaBoard) {
            this.board = arenaBoard;
        }

        /** Player the round belongs to. */
        private Player owner() {
            return player();
        }

        /** Line the action bar shows while the round is being played on the board. */
        private void boardHint() {
            if (board == null) {
                return;
            }
            if (resolved) {
                actionBarKey(player(), "board.finished");
            } else if (revealed.isEmpty()) {
                actionBarKey(player(), "board.mines-count", "count", minesCount, "tiles", tiles());
            } else {
                actionBarKey(player(), "board.cash-out",
                        "prize", plugin.economy().format(wager.amount() * multiplier()));
            }
        }

        /** Closes the board view once the round is over. */
        private void boardDone() {
            if (board == null) {
                return;
            }
            boardHint();
            board.linger();
        }

        /**
         * Leaving the arena ends the round like closing the menu would; in the menu, the
         * clock drives the tiles turning over and the finale.
         */
        @Override
        protected void onTick() {
            ticks++;
            if (board != null) {
                if (!resolved && board.abandoned(player())) {
                    close();
                }
                return;
            }
            boolean moving = turning.values().stream().anyMatch(start -> ticks - start <= FLIP_TICKS * 2)
                    || (endedAt >= 0 && ticks - endedAt <= 6 + 2 * Math.max(mines.size(), revealed.size()) + 18);
            if (moving) {
                render();
            }
        }

        private void adjustMines(int delta) {
            if (placed || resolved) {
                return;
            }
            minesCount = Math.max(game.minMines(), Math.min(game.maxMines(), minesCount + delta));
            refresh();
            boardHint();
        }

        private void reveal(int index) {
            if (resolved || revealed.contains(index)) {
                return;
            }
            placeMines();
            turning.put(index, ticks);
            if (mines.contains(index)) {
                resolved = true;
                hit = index;
                endedAt = ticks;
                if (board != null) {
                    board.exploded(index);
                }
                double payout = game.settle(player(), wager, 0);
                render();
                game.announceResult(player(), false,
                        plugin.messages().forSender(player(), "panel.mines.boom"));
                game.info(player(), game.title(player()));
                game.message(player(), "panel.mines.lost",
                        "tile", index + 1, "bet", plugin.economy().format(wager.amount()));
                game.showResult(player(), wager.amount(), payout);
                game.sound(player(), Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.8f);
                game.offerReplay(player());
                boardDone();
                return;
            }
            revealed.add(index);
            // Every safe tile rings a little higher than the last one.
            game.sound(player(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f,
                    (float) Math.min(2.0, 0.7 + 0.07 * revealed.size()));
            if (board != null) {
                board.revealed(index, multiplier());
            }
            if (revealed.size() >= tiles() - minesCount) {
                // Clean board: it is cashed out automatically.
                cashOut();
                return;
            }
            refresh();
            boardHint();
        }

        private void cashOut() {
            if (resolved || revealed.isEmpty()) {
                return;
            }
            resolved = true;
            cashed = true;
            endedAt = ticks;
            double multiplier = multiplier();
            double payout = game.settle(player(), wager, multiplier);
            if (board != null) {
                board.cashed(payout);
            }
            render();
            game.announceResult(player(), true,
                    plugin.messages().forSender(player(), "panel.mines.cashed-subtitle",
                            "multiplier", Text.multiplier(multiplier)));
            game.info(player(), game.title(player()));
            game.message(player(), "panel.mines.cashed",
                    "multiplier", Text.multiplier(multiplier),
                    "safe", revealed.size(), "total", tiles() - minesCount);
            game.showResult(player(), wager.amount(), payout);
            game.sound(player(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.3f);
            game.offerReplay(player());
            boardDone();
        }

        @Override
        protected void onClose() {
            if (board != null) {
                board.close();
            }
            if (resolved) {
                return;
            }
            resolved = true;
            if (revealed.isEmpty()) {
                // They never revealed anything: the stake is refunded.
                game.refund(wager);
                return;
            }
            // With tiles already revealed the mines are placed and every revealed tile was
            // a real risk taken: leaving cashes out what was won, never a free peek.
            double multiplier = multiplier();
            double payout = game.settle(player(), wager, multiplier);
            game.message(player(), "games.closed-cashed",
                    "multiplier", Text.multiplier(multiplier),
                    "prize", plugin.economy().format(payout));
        }

        @Override
        public String sessionId() {
            return "mines";
        }
    }

    /**
     * The round painted on the arena: a chessboard of grey tiles inside a frame of lights
     * in the colour of the risk of the next pick, chasing faster as it grows. A safe tile
     * flips to emerald with what it pays rising from it; a mine blows up into magma and
     * the rest of the mines go off one by one; cashing out turns the path to gold. The
     * block on the frame south of the board is the cashier, blinking gold whenever there
     * is something to collect, with the two blocks that choose the mines beside it.
     */
    private final class MinesBoard extends ArenaBoard {

        /** Blocks west and east of the cashier that raise and lower the mine count. */
        private static final int MARKER = 2;

        private final MinesGui gui;
        private final UUID owner;
        private final int collectDz;
        /** How each tile looks once the finale reached it. */
        private final java.util.Map<Integer, Material> ending = new java.util.HashMap<>();

        MinesBoard(MinesGui gui, ArenaStage stage) {
            super(plugin, "mines", stage, boardGrid());
            this.gui = gui;
            this.owner = gui.owner().getUniqueId();
            this.collectDz = grid().originZ() + grid().rows();
        }

        @Override
        public boolean accepts(Player player) {
            return player.getUniqueId().equals(owner);
        }

        @Override
        public void click(Player player, Block block, int cell) {
            if (gui.resolved) {
                hint(player);
                return;
            }
            if (cell >= 0 && cell < tiles()) {
                gui.reveal(cell);
                return;
            }
            if (isAt(block, 0, 0, collectDz)) {
                if (gui.revealed.isEmpty()) {
                    hint(player);
                    return;
                }
                gui.cashOut();
                return;
            }
            if (!gui.placed && (isAt(block, -MARKER, 0, collectDz) || isAt(block, MARKER, 0, collectDz))) {
                gui.adjustMines(isAt(block, -MARKER, 0, collectDz) ? -1 : 1);
                return;
            }
            hint(player);
        }

        @Override
        public void hint(Player player) {
            if (!player.getUniqueId().equals(owner)) {
                actionBarKey(player, "board.other-player", "player", gui.owner().getName());
            } else if (gui.resolved) {
                actionBarKey(player, "board.finished");
            } else if (gui.revealed.isEmpty()) {
                actionBarKey(player, "board.mines-count", "count", gui.minesCount, "tiles", tiles());
            } else {
                actionBarKey(player, "board.cash-out",
                        "prize", plugin.economy().format(gui.wager.amount() * gui.multiplier()));
            }
        }

        @Override
        protected boolean reserved(int dx, int dz) {
            return dz == collectDz && (dx == 0 || dx == -MARKER || dx == MARKER);
        }

        @Override
        protected void onOpen() {
            paint();
            gui.boardHint();
        }

        @Override
        protected void onClose() {
            gui.close();
        }

        /** The cashier blinks while there is a prize on it. */
        @Override
        protected void onAnimate(int age) {
            if (age % 10 == 0 && !gui.resolved && !gui.revealed.isEmpty()) {
                paintAt(0, 0, collectDz, age % 20 == 0 ? Material.GOLD_BLOCK : Material.RAW_GOLD_BLOCK);
            }
        }

        /** A safe tile: it flips to emerald and what the round pays now rises from it. */
        void revealed(int cell, double multiplier) {
            flip(cell, 2, Material.WHITE_CONCRETE, Material.LIME_CONCRETE);
            burst(cell, org.bukkit.Particle.HAPPY_VILLAGER, 10, 0.3, 0.0);
            popText(cell, Text.c("&a&l" + Text.multiplier(multiplier)));
        }

        /**
         * A mine: a flash, a blast and a crater of magma, then every other mine goes off
         * after it, one by one, and the tiles that were safe show in dim green.
         */
        void exploded(int cell) {
            ending.put(cell, Material.MAGMA_BLOCK);
            flip(cell, 2, Material.WHITE_CONCRETE, Material.RED_CONCRETE);
            burst(cell, org.bukkit.Particle.EXPLOSION_EMITTER, 1, 0.0, 0.0);
            burst(cell, org.bukkit.Particle.LAVA, 12, 0.4, 0.1);
            sound(cell, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.8f);
            marquee(Material.RED_CONCRETE, Material.REDSTONE_BLOCK, 0);
            List<Integer> chain = new ArrayList<>(gui.mines);
            chain.remove(Integer.valueOf(cell));
            int gap = chainGap(chain.size());
            for (int i = 0; i < chain.size(); i++) {
                int mine = chain.get(i);
                later(8 + i * gap, () -> {
                    ending.put(mine, Material.TNT);
                    flip(mine, 2, Material.ORANGE_CONCRETE);
                    paintCell(mine, Material.TNT);
                    burst(mine, org.bukkit.Particle.LARGE_SMOKE, 6, 0.25, 0.02);
                    sound(mine, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 0.8f, 0.7f);
                });
            }
            later(10 + chain.size() * gap, this::showSafe);
        }

        /**
         * Cashing out: the path turns to gold tile by tile from the cashier outwards, the
         * lights race round in gold, and then the mines show where they were.
         */
        void cashed(double payout) {
            marquee(Material.GOLD_BLOCK, Material.OCHRE_FROGLIGHT, 1);
            List<Integer> path = new ArrayList<>(gui.revealed);
            path.sort(java.util.Comparator.comparingInt(c -> Math.abs(grid().dx(c)) + Math.abs(collectDz - grid().dz(c))));
            for (int i = 0; i < path.size(); i++) {
                int cell = path.get(i);
                later(i * 2, () -> {
                    ending.put(cell, Material.GOLD_BLOCK);
                    flip(cell, 2, Material.YELLOW_CONCRETE);
                    paintCell(cell, Material.GOLD_BLOCK);
                    burst(cell, org.bukkit.Particle.WAX_ON, 6, 0.3, 0.0);
                    sound(cell, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.2f + 0.05f * Math.min(16, path.indexOf(cell)));
                });
            }
            int last = path.isEmpty() ? -1 : path.get(path.size() - 1);
            later(path.size() * 2 + 2, () -> {
                if (last >= 0) {
                    popText(last, Text.c("&6&l+" + plugin.economy().format(payout)));
                    burst(last, org.bukkit.Particle.TOTEM_OF_UNDYING, 30, 0.5, 0.3);
                }
                for (int mine : gui.mines) {
                    ending.put(mine, Material.TNT);
                    paintCell(mine, Material.TNT);
                }
                showSafe();
            });
        }

        /** The tiles nobody opened that were safe, in dim green. */
        private void showSafe() {
            for (int cell = 0; cell < tiles(); cell++) {
                if (!ending.containsKey(cell) && !gui.revealed.contains(cell) && !gui.mines.contains(cell)) {
                    ending.put(cell, Material.LIME_TERRACOTTA);
                    paintCell(cell, Material.LIME_TERRACOTTA);
                }
            }
        }

        /** Ticks between two mines of the chain, so even 24 of them finish in time. */
        private int chainGap(int mines) {
            return Math.max(1, Math.min(4, 48 / Math.max(1, mines)));
        }

        /**
         * Paints the whole round: tiles, the filler of a grid the configuration does
         * not fill, the frame of lights, the cashier and the two blocks that choose how
         * many mines there are, both of them only before the first reveal.
         */
        void paint() {
            for (int cell = 0; cell < tiles(); cell++) {
                paintCell(cell, cellMaterial(cell));
            }
            for (int cell = tiles(); cell < grid().cellCount(); cell++) {
                paintCell(cell, boardFiller());
            }
            boolean choosing = !gui.placed && !gui.resolved;
            if (!gui.resolved) {
                BoardStyle.Risk risk = BoardStyle.Risk.of(gui.risk());
                marquee(risk.body(), risk.bulb(), switch (risk) {
                    case LOW -> 6;
                    case MEDIUM -> 4;
                    case HIGH -> 3;
                    case DEADLY -> 2;
                });
            }
            paintAt(0, 0, collectDz, collectMaterial());
            paintAt(-MARKER, 0, collectDz, choosing ? Material.RED_CONCRETE : Material.POLISHED_BLACKSTONE);
            paintAt(MARKER, 0, collectDz, choosing ? Material.LIME_CONCRETE : Material.POLISHED_BLACKSTONE);
            Player viewer = gui.owner();
            boolean canRevealMore = gui.revealed.size() < tiles() - gui.minesCount;
            double next = canRevealMore
                    ? MinesTable.multiplier(tiles(), gui.minesCount, gui.revealed.size() + 1, houseEdge())
                    : 0;
            double current = gui.revealed.isEmpty() ? 0 : gui.multiplier();
            BoardStyle.Risk risk = BoardStyle.Risk.of(gui.risk());
            int safe = tiles() - gui.minesCount;
            status(Text.c(plugin.messages().forSender(viewer, choosing
                            ? "board.mines-status-choosing" : "board.mines-status",
                    "count", gui.minesCount, "tiles", tiles(),
                    "next", Text.multiplier(next),
                    "current", Text.multiplier(current),
                    "prize", plugin.economy().format(gui.wager.amount() * current))
                    + "\n" + plugin.messages().forSender(viewer, "board.mines-progress",
                    "bar", Text.bar(safe <= 0 ? 0 : gui.revealed.size() / (double) safe, 12, "&a█", "&8█"),
                    "revealed", gui.revealed.size(), "safe", safe,
                    "risk", risk.colour() + Text.percent(gui.risk()))));
        }

        private Material cellMaterial(int cell) {
            Material ended = ending.get(cell);
            if (ended != null) {
                return ended;
            }
            if (gui.revealed.contains(cell)) {
                return Material.EMERALD_BLOCK;
            }
            return BoardStyle.checker(cell, grid().columns(), boardTile(), Material.LIGHT_GRAY_CONCRETE_POWDER);
        }

        private Material collectMaterial() {
            return !gui.resolved && !gui.revealed.isEmpty()
                    ? Material.GOLD_BLOCK : Material.POLISHED_BLACKSTONE;
        }
    }
}
