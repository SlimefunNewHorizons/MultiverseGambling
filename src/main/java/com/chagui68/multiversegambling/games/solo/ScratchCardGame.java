package com.chagui68.multiversegambling.games.solo;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.engine.ScratchCardTable;
import com.chagui68.multiversegambling.engine.ScratchCardTable.Face;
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
import java.util.List;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Scratch card.
 *
 * <p>All the math lives in {@link ScratchCardTable}, which is pure Java and covered by
 * tests: this class only paints the card.</p>
 */
public final class ScratchCardGame extends AbstractSoloGame implements BoardGame {

    private final ScratchCardTable table = new ScratchCardTable();

    public ScratchCardGame(MultiverseGamblingPlugin plugin) {
        super(plugin, GameMeta.builder("scratch", "Scratch Card", GameCategory.SOLO, Material.MAP)
                .desc("&7Reveal three tiles out of nine.",
                        "&7Three of a kind pay the symbol prize",
                        "&7and two of a kind give part of it back.")
                .build());
    }

    @Override
    public BoardGrid boardGrid() {
        return BoardGrid.centered(3, 3);
    }

    @Override
    public int boardCells() {
        return ScratchCardTable.CELLS;
    }

    @Override
    public Material boardTile() {
        return Material.IRON_BLOCK;
    }

    @Override
    protected void start(Player player, double bet) {
        Wager wager = stake(player, bet);
        if (wager == null) {
            return;
        }
        List<Face> card = table.newCard(() -> plugin.fair().roll(player.getUniqueId()));
        ScratchGui gui = new ScratchGui(plugin, player, this, wager, card);
        ArenaStage stage = boardStageFor(player);
        if (stage != null) {
            ScratchBoard board = new ScratchBoard(gui, stage);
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

    /**
     * Pays the card according to the player's picks.
     */
    public double resolve(Player player, Wager wager, List<Face> picked) {
        return settle(player, wager, table.payout(picked));
    }

    private static Material iconOf(Face face) {
        return switch (face) {
            case CHERRY -> Material.SWEET_BERRIES;
            case LEMON -> Material.YELLOW_DYE;
            case BELL -> Material.BELL;
            case DIAMOND -> Material.DIAMOND;
            case SEVEN -> Material.GOLD_INGOT;
            case CROWN -> Material.NETHER_STAR;
        };
    }

    /**
     * Block a card face is painted with on the arena board, one colour each.
     */
    static Material blockOf(Face face) {
        return switch (face) {
            case CHERRY -> Material.RED_CONCRETE;
            case LEMON -> Material.YELLOW_CONCRETE;
            case BELL -> Material.GOLD_BLOCK;
            case DIAMOND -> Material.DIAMOND_BLOCK;
            case SEVEN -> Material.EMERALD_BLOCK;
            case CROWN -> Material.AMETHYST_BLOCK;
        };
    }

    /**
     * The same face, dimmed, for the tiles the player did not pick: the card is shown
     * whole at the end, but what counted stands out.
     */
    static Material dimOf(Face face) {
        return switch (face) {
            case CHERRY -> Material.RED_TERRACOTTA;
            case LEMON -> Material.YELLOW_TERRACOTTA;
            case BELL -> Material.RAW_GOLD_BLOCK;
            case DIAMOND -> Material.LIGHT_BLUE_TERRACOTTA;
            case SEVEN -> Material.GREEN_TERRACOTTA;
            case CROWN -> Material.PURPLE_TERRACOTTA;
        };
    }

    /**
     * Name of a card face in the language of the reader.
     */
    String faceName(Player viewer, Face face) {
        return plugin.messages().forSenderOr(viewer, "panel.scratch.face." + face.id(), face.id());
    }

    /**
     * The picked tiles that make the prize: the three of a kind, or the pair.
     */
    static List<Integer> matching(List<Face> card, List<Integer> picked) {
        List<Integer> out = new ArrayList<>();
        for (int cell : picked) {
            int same = 0;
            for (int other : picked) {
                if (card.get(other) == card.get(cell)) {
                    same++;
                }
            }
            if (same >= 2) {
                out.add(cell);
            }
        }
        return out;
    }

    private final class ScratchGui extends Gui {

        /** Ticks each step of the scratching lasts in the menu. */
        private static final int SCRATCH_TICKS = 2;

        private final ScratchCardGame game;
        private final Wager wager;
        private final List<Face> card;
        private final List<Integer> picked = new ArrayList<>();
        /** Arena board the round is painted on, or null when it uses this menu. */
        private ScratchBoard board;
        private boolean resolved;
        private double payout;
        /** Clock of the menu animations. */
        private int ticks;
        /** Tick each tile started being scratched, by tile. */
        private final java.util.Map<Integer, Integer> scratching = new java.util.HashMap<>();
        private int endedAt = -1;

        ScratchGui(MultiverseGamblingPlugin plugin, Player player, ScratchCardGame game, Wager wager, List<Face> card) {
            super(plugin, player, 5, plugin.messages().forSender(player, "panel.scratch.title",
                    "game", displayName(player)));
            this.game = game;
            this.wager = wager;
            this.card = card;
        }

        /**
         * The card: silver foil to scratch, framed in magenta, gold when it wins and grey
         * when it does not.
         */
        @Override
        protected void render() {
            if (board != null) {
                board.paint();
                return;
            }
            clearActions();
            Material accent = Material.MAGENTA_STAINED_GLASS_PANE;
            if (resolved && endedAt >= 0) {
                boolean won = payout > wager.amount();
                boolean blink = (ticks - endedAt) / 3 % 2 == 0 && ticks - endedAt < 24;
                accent = won ? (blink ? Material.YELLOW_STAINED_GLASS_PANE : Material.MAGENTA_STAINED_GLASS_PANE)
                        : payout > 0 ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE;
            }
            frame(accent);

            set(4, Items.of(Material.MAP)
                    .name(label(player(), "panel.scratch.card"))
                    .lore(labelLore(player(), "panel.scratch.card-lore",
                            "bet", plugin.economy().format(wager.amount()),
                            "picked", picked.size(),
                            "picks", ScratchCardTable.PICKS,
                            "pair", Text.multiplier(ScratchCardTable.PAIR_PAYOUT),
                            "rtp", Text.percent(game.table.rtp())))
                    .glow(true)
                    .build());

            List<Integer> winners = resolved ? matching(card, picked) : List.of();
            int[] slots = {11, 12, 13, 20, 21, 22, 29, 30, 31};
            for (int index = 0; index < ScratchCardTable.CELLS; index++) {
                final int cell = index;
                int slot = slots[cell];
                boolean shown = picked.contains(cell) || resolved;
                Face face = card.get(cell);
                Integer started = scratching.get(cell);
                int frame = started == null ? 99 : (ticks - started) / SCRATCH_TICKS;
                if (!shown) {
                    set(slot, Items.of(Material.IRON_BLOCK)
                            .name(label(player(), "panel.scratch.hidden"))
                            .lore(label(player(), "panel.scratch.click-reveal"))
                            .build(), e -> reveal(cell));
                } else if (frame < 2) {
                    // The foil comes off in two strokes before the symbol shows.
                    set(slot, Items.of(frame == 0 ? Material.LIGHT_GRAY_CONCRETE_POWDER
                            : Material.WHITE_CONCRETE_POWDER).name(" ").build());
                } else {
                    boolean winner = winners.contains(cell);
                    set(slot, Items.of(iconOf(face))
                            .name(game.faceName(player(), face))
                            .lore(picked.contains(cell)
                                            ? label(player(), "panel.scratch.picked")
                                            : label(player(), "panel.scratch.not-picked"),
                                    label(player(), "panel.scratch.triple-pays",
                                            "multiplier", Text.multiplier(face.triple())))
                            .amount(winner ? winners.size() : 1)
                            .glow(winner || (!resolved && picked.contains(cell)))
                            .build());
                }
            }

            int remaining = ScratchCardTable.PICKS - picked.size();
            set(40, Items.of(remaining > 0 ? Material.CLOCK : Material.EMERALD_BLOCK)
                    .name(remaining > 0
                            ? label(player(), "panel.scratch.picks-left", "picks", remaining)
                            : label(player(), "panel.scratch.complete"))
                    .lore(label(player(), "panel.scratch.complete-lore"))
                    .build());

            set(36, Items.of(Material.BARRIER)
                    .name(label(player(), "panel.common.close"))
                    .lore(resolved ? label(player(), "panel.scratch.done-lore")
                            : label(player(), "panel.common.refund-lore"))
                    .build(), e -> close());
        }

        private void reveal(int index) {
            if (resolved || picked.contains(index) || picked.size() >= ScratchCardTable.PICKS) {
                return;
            }
            picked.add(index);
            scratching.put(index, ticks);
            game.sound(player(), Sound.ITEM_BRUSH_BRUSHING_GENERIC, 0.9f, 1.0f);
            game.sound(player(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.1f + picked.size() * 0.25f);
            if (board != null) {
                board.scratched(index);
            }
            if (picked.size() < ScratchCardTable.PICKS) {
                refresh();
                boardHint();
                return;
            }

            resolved = true;
            endedAt = ticks;
            List<Face> chosen = picked.stream().map(card::get).toList();
            payout = game.resolve(player(), wager, chosen);
            if (board != null) {
                board.finished(payout);
            }
            render();

            game.announceResult(player(), payout > wager.amount(),
                    payout > 0 ? "&f" + plugin.economy().format(payout)
                            : plugin.messages().forSender(player(), "panel.common.no-prize"));
            game.info(player(), game.title(player()));
            game.message(player(), "panel.scratch.scratched",
                    "faces", chosen.stream().map(face -> game.faceName(player(), face))
                            .reduce((a, b) -> a + "&7, " + b).orElse("-"));
            game.showResult(player(), wager.amount(), payout);
            game.sound(player(), payout > wager.amount() ? Sound.ENTITY_PLAYER_LEVELUP : Sound.ENTITY_VILLAGER_NO,
                    0.9f, payout > wager.amount() ? 1.3f : 0.9f);
            game.offerReplay(player());
            boardDone();
        }

        /**
         * Hands the round over to the arena board, or takes it back when the board
         * could not be taken.
         */
        private void attach(ScratchBoard arenaBoard) {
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
            } else {
                actionBarKey(player(), "panel.scratch.picks-left",
                        "picks", ScratchCardTable.PICKS - picked.size());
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
         * clock drives the scratching and the flashing frame of the result.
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
            boolean moving = scratching.values().stream().anyMatch(start -> ticks - start <= SCRATCH_TICKS * 2)
                    || (endedAt >= 0 && ticks - endedAt <= 26);
            if (moving) {
                render();
            }
        }

        @Override
        protected void onClose() {
            if (board != null) {
                board.close();
            }
            if (resolved) {
                return;
            }
            if (picked.isEmpty()) {
                // Nothing was scratched yet: the card was never seen, the stake comes back.
                game.refund(wager);
                return;
            }
            // Something was already scratched: leaving finishes the card with random
            // tiles instead of refunding it, or a bad start could simply be walked away from.
            resolved = true;
            List<Integer> hidden = new java.util.ArrayList<>();
            for (int cell = 0; cell < ScratchCardTable.CELLS; cell++) {
                if (!picked.contains(cell)) {
                    hidden.add(cell);
                }
            }
            while (picked.size() < ScratchCardTable.PICKS && !hidden.isEmpty()) {
                int index = plugin.fair().rollInt(player().getUniqueId(), hidden.size());
                picked.add(hidden.remove(index));
            }
            List<Face> chosen = picked.stream().map(card::get).toList();
            double payout = game.resolve(player(), wager, chosen);
            if (player().isOnline()) {
                game.message(player(), "panel.scratch.scratched",
                        "faces", chosen.stream().map(face -> game.faceName(player(), face))
                                .reduce((a, b) -> a + "&7, " + b).orElse("-"));
                game.showResult(player(), wager.amount(), payout);
            }
        }

        @Override
        public String sessionId() {
            return "scratch";
        }
    }

    /**
     * The card painted on the arena: silver foil tiles inside a frame of magenta lights.
     * Scratching a tile throws up dust and sounds like a brush before the colour of its
     * symbol shows, with the symbol itself floating and turning over it. At the end the
     * rest of the card is uncovered dimmed, the winning tiles flash and the lights turn
     * gold, green for a pair, or go dark.
     */
    private final class ScratchBoard extends ArenaBoard {

        private final ScratchGui gui;
        private final UUID owner;

        ScratchBoard(ScratchGui gui, ArenaStage stage) {
            super(plugin, "scratch", stage, boardGrid());
            this.gui = gui;
            this.owner = gui.owner().getUniqueId();
        }

        @Override
        public boolean accepts(Player player) {
            return player.getUniqueId().equals(owner);
        }

        @Override
        public void click(Player player, Block block, int cell) {
            if (cell >= 0 && !gui.resolved) {
                gui.reveal(cell);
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
            } else {
                actionBarKey(player, "panel.scratch.picks-left",
                        "picks", ScratchCardTable.PICKS - gui.picked.size());
            }
        }

        @Override
        protected void onOpen() {
            marquee(Material.MAGENTA_CONCRETE, Material.PEARLESCENT_FROGLIGHT, 4);
            paint();
            gui.boardHint();
        }

        @Override
        protected void onClose() {
            gui.close();
        }

        /** The foil comes off: dust, a brush, and the symbol floating over the colour. */
        void scratched(int cell) {
            flip(cell, 3, Material.LIGHT_GRAY_CONCRETE_POWDER, Material.WHITE_CONCRETE_POWDER);
            burst(cell, org.bukkit.Particle.WHITE_ASH, 30, 0.35, 0.02);
            sound(cell, Sound.ITEM_BRUSH_BRUSHING_GENERIC, 1.0f, 1.0f);
            Face face = gui.card.get(cell);
            later(6, () -> icon(cell, new ItemStack(iconOf(face))));
        }

        /**
         * The card is settled: the rest is uncovered dimmed, the tiles that pay flash and
         * the lights show the result.
         */
        void finished(double payout) {
            List<Integer> winners = matching(gui.card, gui.picked);
            boolean won = payout > gui.wager.amount();
            later(8, () -> {
                for (int cell = 0; cell < ScratchCardTable.CELLS; cell++) {
                    if (!gui.picked.contains(cell)) {
                        int dimmed = cell;
                        flip(dimmed, 2, Material.LIGHT_GRAY_CONCRETE_POWDER);
                        paintCell(dimmed, dimOf(gui.card.get(dimmed)));
                    }
                }
                if (winners.isEmpty()) {
                    marquee(Material.GRAY_CONCRETE, Material.GRAY_CONCRETE, 0);
                    return;
                }
                marquee(won ? Material.GOLD_BLOCK : Material.LIME_CONCRETE,
                        won ? Material.OCHRE_FROGLIGHT : Material.VERDANT_FROGLIGHT, won ? 1 : 2);
                for (int cell : winners) {
                    Material face = blockOf(gui.card.get(cell));
                    flip(cell, 3, Material.GLOWSTONE, face, Material.GLOWSTONE, face, Material.GLOWSTONE);
                    paintCell(cell, face);
                    burst(cell, won ? org.bukkit.Particle.TOTEM_OF_UNDYING : org.bukkit.Particle.HAPPY_VILLAGER,
                            won ? 25 : 10, 0.4, won ? 0.25 : 0.0);
                }
                int centre = winners.get(0);
                popText(centre, Text.c((won ? "&6&l+" : "&a+") + plugin.economy().format(payout)));
                sound(centre, won ? Sound.ENTITY_FIREWORK_ROCKET_TWINKLE : Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.2f);
            });
        }

        /**
         * Paints the card: foil still to scratch, the rest with the symbol that came up,
         * and the state of the card above it.
         */
        void paint() {
            for (int cell = 0; cell < ScratchCardTable.CELLS; cell++) {
                boolean picked = gui.picked.contains(cell);
                if (picked) {
                    paintCell(cell, blockOf(gui.card.get(cell)));
                } else if (!gui.resolved) {
                    paintCell(cell, BoardStyle.checker(cell, grid().columns(), Material.IRON_BLOCK, Material.SMOOTH_STONE));
                }
            }
            Player viewer = gui.owner();
            int left = ScratchCardTable.PICKS - gui.picked.size();
            double top = 0;
            for (Face face : Face.values()) {
                top = Math.max(top, face.triple());
            }
            status(Text.c(plugin.messages().forSender(viewer, "board.scratch-status",
                    "left", left,
                    "dots", "&d" + "●".repeat(gui.picked.size()) + "&8" + "●".repeat(Math.max(0, left)),
                    "top", Text.multiplier(top),
                    "bet", plugin.economy().format(gui.wager.amount()))));
        }
    }
}
