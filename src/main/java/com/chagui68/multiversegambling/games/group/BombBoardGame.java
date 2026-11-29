package com.chagui68.multiversegambling.games.group;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.engine.Rng;
import com.chagui68.multiversegambling.fair.FairnessService;
import com.chagui68.multiversegambling.game.AbstractGroupGame;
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
 * Bomb board.
 *
 * <p>One single board with hidden bombs and players revealing tiles in turns.
 * Whoever hits a bomb is out and their money stays in the pot. Bombs are placed with
 * the provably fair mix of the casino, so the position of each one is
 * reproducible a posteriori.</p>
 */
public final class BombBoardGame extends AbstractGroupGame implements BoardGame {

    private final Set<Integer> bombs = new LinkedHashSet<>();
    private final Set<Integer> revealed = new LinkedHashSet<>();
    private final List<UUID> order = new ArrayList<>();
    private final Set<UUID> alive = new LinkedHashSet<>();
    /** Seat of every player of the round, which gives them their colour on the board. */
    private final java.util.Map<UUID, Integer> seats = new java.util.HashMap<>();
    /** Who opened each tile, so the board shows it in their colour. */
    private final java.util.Map<Integer, UUID> openedBy = new java.util.HashMap<>();
    private int turnIndex;
    private int turnTicks;
    private BombBoardGui board;
    /** Board of the round painted on the arena blocks, or null when it uses the menus. */
    private BombBoardArena arena;
    private boolean counting;

    public BombBoardGame(MultiverseGamblingPlugin plugin) {
        super(plugin, GameMeta.builder("bomb-board", "Bomb Board", GameCategory.GROUP, Material.GUNPOWDER)
                .desc("&7A board with hidden bombs.",
                        "&7Players take turns revealing one tile.",
                        "&7The last one standing takes the pot.")
                .players(2, 12)
                .build());
    }

    private int size() {
        return Math.min(54, plugin.config().bombBoardSize());
    }

    private int bombCount() {
        return Math.max(1, Math.min(size() - 1, plugin.config().bombBoardBombs()));
    }

    @Override
    public BoardGrid boardGrid() {
        return BoardGrid.centered(9, (int) Math.ceil(size() / 9.0));
    }

    @Override
    public int boardCells() {
        return size();
    }

    @Override
    public Material boardTile() {
        return Material.GRAY_CONCRETE;
    }

    private UUID current() {
        if (order.isEmpty()) {
            return null;
        }
        if (turnIndex >= order.size()) {
            turnIndex = 0;
        }
        return order.get(turnIndex % order.size());
    }

    @Override
    protected boolean houseDuelAvailable() {
        return true;
    }

    /**
     * Against the house, the dealer takes turns with the player, the player first, and
     * whoever meets a bomb first loses. That is the revolver of the russian roulette with
     * tiles for chambers, so the same exact table pays it.
     */
    @Override
    protected double houseDuelMultiplier(Player player) {
        return com.chagui68.multiversegambling.engine.HouseDuelTable.multiplier(size(), bombCount(),
                plugin.config().houseEdge());
    }

    @Override
    protected void onRoundStart() {
        bombs.clear();
        revealed.clear();
        order.clear();
        order.addAll(pot.participants());
        if (houseDuelActive()) {
            order.add(FairnessService.HOUSE);
            broadcastPlain("group.bomb-board.duel-intro",
                    "multiplier", Text.multiplier(houseDuelMultiplier(null)));
        }
        alive.clear();
        alive.addAll(order);
        seats.clear();
        openedBy.clear();
        for (int seat = 0; seat < order.size(); seat++) {
            seats.put(order.get(seat), seat);
        }
        turnIndex = 0;
        turnTicks = 0;
        counting = true;
        timer = 0;

        // Provably fair placement: the tiles are shuffled with a casino roll.
        double[] rolls = plugin.fair().rolls(FairnessService.HOUSE, size());
        List<Integer> cells = new ArrayList<>(size());
        for (int i = 0; i < size(); i++) {
            cells.add(i);
        }
        cells.sort((a, b) -> Double.compare(rolls[a], rolls[b]));
        for (int i = 0; i < bombCount(); i++) {
            bombs.add(cells.get(i));
        }

        broadcastRoundHeader();
        broadcastPlain("group.bomb-board.board",
                "pot", plugin.economy().format(pot.total()),
                "tiles", size(), "bombs", bombCount());
        broadcastPlain("group.bomb-board.playing", "players", order.size());
        arena = openArena();
    }

    /**
     * The board painted on the arena blocks, or {@code null} when the round is played
     * with the menus. Without {@code world.animations.teleport-players} the blocks are
     * only used when the room is already standing in the arena.
     */
    private BombBoardArena openArena() {
        ArenaStage stage = gatherArena();
        if (stage == null || (!plugin.config().worldAnimationsTeleport() && !anyoneAtArena(stage))) {
            return null;
        }
        BombBoardArena candidate = new BombBoardArena(stage);
        return candidate.open() ? candidate : null;
    }

    private boolean anyoneAtArena(ArenaStage stage) {
        for (UUID id : pot.participants()) {
            Player player = online(id);
            if (player != null && player.getWorld() == stage.world()
                    && stage.arena().contains(player.getLocation().getBlockX(),
                    player.getLocation().getBlockZ())) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void tickRound() {
        if (alive.size() <= 1) {
            settle();
            return;
        }
        if (counting) {
            timer++;
            if (timer % 20 == 0) {
                actionBarAllKey("group.bomb-board.ready", "seconds", 3 - timer / 20);
                soundAll(Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.3f);
            }
            if (arena != null && timer % 20 == 1) {
                arena.startLight(timer / 20);
            }
            if (timer >= 60) {
                counting = false;
                openBoard();
            }
            return;
        }

        UUID currentId = current();
        if (currentId == null) {
            return;
        }
        turnTicks++;
        if (isHouse(currentId)) {
            // The dealer thinks for a second and a half, then opens a tile at random.
            if (turnTicks == 1) {
                actionBarAllKey("board.other-turn", "player", houseName());
            }
            if (turnTicks >= 30) {
                List<Integer> free = freeCells();
                if (free.isEmpty()) {
                    settle();
                    return;
                }
                reveal(currentId, free.get(plugin.fair().rollInt(FairnessService.HOUSE, free.size())));
            }
            return;
        }
        int limit = plugin.config().bombBoardTurnSeconds() * 20;
        if (arena != null) {
            arena.turnClock(currentId, limit - turnTicks);
        }
        Player player = online(currentId);
        if (player != null) {
            int left = Math.max(0, (limit - turnTicks) / 20);
            actionBarKey(player, "group.bomb-board.your-turn",
                    "seconds", left, "pot", plugin.economy().format(pot.total()));
        }
        if (turnTicks >= limit) {
            // No decision made: a random tile is revealed.
            List<Integer> free = freeCells();
            if (free.isEmpty()) {
                settle();
                return;
            }
            broadcastPlain("group.bomb-board.out-of-time", "player", playerName(currentId));
            reveal(currentId, Rng.pick(free));
        }
    }

    private List<Integer> freeCells() {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < size(); i++) {
            if (!revealed.contains(i)) {
                free.add(i);
            }
        }
        return free;
    }

    private void openBoard() {
        UUID currentId = current();
        if (currentId == null) {
            return;
        }
        if (isHouse(currentId)) {
            if (arena != null) {
                arena.paint();
            }
            return;
        }
        Player player = online(currentId);
        if (player == null) {
            return;
        }
        if (arena != null) {
            arena.beginTurn(player);
            return;
        }
        if (board != null) {
            board.close();
        }
        board = new BombBoardGui(plugin, player, this);
        board.show();
        player.sendMessage(plugin.messages().componentPlainFor(player,
                "group.bomb-board.turn-hint", "bombs", bombCount()));
        soundAll(Sound.BLOCK_ANVIL_LAND, 0.6f, 1.2f);
    }

    /**
     * A player reveals a tile.
     */
    public void reveal(UUID playerId, int cell) {
        if (cell < 0 || cell >= size() || revealed.contains(cell)) {
            return;
        }
        UUID currentId = current();
        if (currentId == null || !currentId.equals(playerId)) {
            return;
        }
        revealed.add(cell);
        openedBy.put(cell, playerId);
        turnTicks = 0;
        if (arena != null) {
            arena.opened(cell, playerId, bombs.contains(cell));
        }

        if (bombs.contains(cell)) {
            alive.remove(playerId);
            soundAll(Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.8f);
            broadcastPlain("group.bomb-board.boom",
                    "player", playerName(playerId),
                    "tile", cell + 1,
                    "amount", plugin.economy().format(pot.amountOf(playerId)));
            if (board != null) {
                board.close();
                board = null;
            }
            order.remove(playerId);
            if (turnIndex >= order.size()) {
                turnIndex = 0;
            }
            if (alive.size() <= 1) {
                settle();
                return;
            }
            broadcastPlain("group.bomb-board.pot-now",
                    "pot", plugin.economy().format(pot.total()), "alive", alive.size());
            openBoard();
            return;
        }

        Player player = online(playerId);
        if (player != null) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.4f);
        }
        broadcastPlain("group.bomb-board.revealed",
                "player", playerName(playerId),
                "tile", cell + 1,
                "revealed", revealed.size(), "tiles", size());
        turnIndex++;
        if (turnIndex >= order.size()) {
            turnIndex = 0;
        }
        if (freeCells().isEmpty()) {
            settle();
            return;
        }
        openBoard();
    }

    private void settle() {
        if (board != null) {
            board.close();
            board = null;
        }
        if (arena != null) {
            // Last frame: the bombs go off one by one, the winner's tiles turn to gold and
            // the board is left standing until the finale is over.
            arena.finish(alive.size() == 1 ? alive.iterator().next() : null);
            arena = null;
        }
        if (houseDuelActive()) {
            UUID survivor = alive.isEmpty() ? FairnessService.HOUSE : alive.iterator().next();
            settleHouseDuel(isHouse(survivor) ? -1 : 1, houseDuelMultiplier(null));
            return;
        }
        if (alive.isEmpty()) {
            broadcastPlain("group.bomb-board.no-survivors");
            pot.burn();
            endRound();
            return;
        }
        UUID winner = alive.iterator().next();
        double total = pot.total();
        pot.payAllTo(winner);
        broadcastPlain("group.bomb-board.banner");
        broadcastPlain("group.bomb-board.winner",
                "player", playerName(winner), "pot", plugin.economy().format(total));
        soundAll(Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.1f);
        showTitle(online(winner), "group.bomb-board.title", "group.bomb-board.title-subtitle",
                "prize", plugin.economy().format(total));
        endRound();
    }

    @Override
    public void handleAction(Player player, String action, String[] args) {
        if ("reveal".equals(action) && args.length > 0) {
            try {
                reveal(player.getUniqueId(), Integer.parseInt(args[0]) - 1);
            } catch (NumberFormatException error) {
                message(player, "group.invalid-tile");
            }
            return;
        }
        super.handleAction(player, action, args);
    }

    @Override
    protected void onQuitDuringRound(UUID playerId) {
        alive.remove(playerId);
        order.remove(playerId);
        if (turnIndex >= order.size()) {
            turnIndex = 0;
        }
        if (board != null) {
            board.close();
            board = null;
        }
        if (alive.size() <= 1 && !alive.isEmpty()) {
            settle();
            return;
        }
        if (arena != null) {
            // The turn may have fallen on somebody else: pass it on.
            openBoard();
        }
    }

    @Override
    protected void onRoundEnd() {
        if (board != null) {
            board.close();
            board = null;
        }
        if (arena != null) {
            arena.close();
            arena = null;
        }
        bombs.clear();
        revealed.clear();
        order.clear();
        alive.clear();
        seats.clear();
        openedBy.clear();
        turnIndex = 0;
        turnTicks = 0;
        counting = false;
    }

    /** Colour of a player on the board: their seat, gold for the house. */
    private Material colourOf(UUID id) {
        if (id == null || isHouse(id)) {
            return Material.GOLD_BLOCK;
        }
        return BoardStyle.seat(seats.getOrDefault(id, 0));
    }

    /** Their name in their colour, for the lines over the board. */
    private String colouredName(UUID id) {
        String code = id == null || isHouse(id) ? "&6" : BoardStyle.seatColour(seats.getOrDefault(id, 0));
        return code + playerName(id);
    }

    /**
     * Shared board that only the player holding the turn can click.
     */
    private final class BombBoardGui extends Gui {

        private static final ItemStack FILLER = Items.of(Material.BLACK_STAINED_GLASS_PANE).name(" ").build();

        private final BombBoardGame game;

        BombBoardGui(MultiverseGamblingPlugin plugin, Player player, BombBoardGame game) {
            super(plugin, player, 6, plugin.messages().forSender(player, "panel.bomb-board.title",
                    "game", displayName(player)));
            this.game = game;
        }

        @Override
        protected void render() {
            clearActions();
            UUID turn = game.current();
            frame(turn == null || isHouse(turn) ? Material.YELLOW_STAINED_GLASS_PANE
                    : BoardStyle.seatPane(seats.getOrDefault(turn, 0)));

            set(4, Items.of(Material.GUNPOWDER)
                    .name(label(player(), "panel.bomb-board.info"))
                    .lore(labelLore(player(), "panel.bomb-board.info-lore",
                            "pot", plugin.economy().format(game.pot.total()),
                            "bombs", game.bombCount(),
                            "tiles", game.size(),
                            "revealed", game.revealed.size(),
                            "alive", game.alive.size()))
                    .glow(true)
                    .build());

            for (int cell = 0; cell < game.size() && cell < 45; cell++) {
                final int index = cell;
                int slot = 9 + (cell / 9) * 9 + (cell % 9);
                if (game.revealed.contains(cell)) {
                    boolean bomb = game.bombs.contains(cell);
                    UUID opener = game.openedBy.get(cell);
                    set(slot, Items.of(bomb ? Material.FIRE_CHARGE : game.colourOf(opener))
                            .name(label(player(), bomb
                                    ? "panel.mines.bomb" : "panel.mines.safe"))
                            .lore(label(player(), "panel.mines.tile", "number", cell + 1),
                                    label(player(), "panel.bomb-board.opened-by",
                                            "player", game.colouredName(opener)))
                            .build());
                } else {
                    set(slot, Items.of(BoardStyle.checker(cell, 9, Material.LIGHT_GRAY_CONCRETE,
                                    Material.LIGHT_GRAY_CONCRETE_POWDER))
                            .name(label(player(), "panel.mines.tile", "number", cell + 1))
                            .lore(label(player(), "panel.mines.click-reveal"))
                            .build(), e -> {
                        close();
                        game.reveal(player().getUniqueId(), index);
                    });
                }
            }

            set(49, Items.of(Material.CLOCK)
                    .name(label(player(), "panel.bomb-board.turn",
                            "player", game.playerName(game.current())))
                    .lore(label(player(), "panel.bomb-board.turn-lore"))
                    .build());
        }

        @Override
        public String sessionId() {
            return "tablero-bombs";
        }
    }

    /**
     * The shared board painted on the arena: a chessboard of grey tiles inside a frame of
     * lights in the colour of the player whose turn it is, racing and turning red as their
     * clock runs out. Every safe tile turns the colour of whoever opened it, with their name
     * rising from it; a bomb leaves a crater of magma and a shock wave through the tiles
     * round it. A red, yellow, green light starts the round, and at the end the rest of the
     * bombs go off one by one while the winner's tiles turn to gold.
     */
    private final class BombBoardArena extends ArenaBoard {

        /** How each tile looks once the finale reached it. */
        private final java.util.Map<Integer, Material> ending = new java.util.HashMap<>();

        BombBoardArena(ArenaStage stage) {
            super(plugin, "bomb-board", stage, boardGrid());
        }

        @Override
        public boolean accepts(Player player) {
            UUID turn = current();
            return live() && turn != null && player.getUniqueId().equals(turn);
        }

        @Override
        public void click(Player player, Block block, int cell) {
            if (cell >= 0 && cell < size()) {
                reveal(player.getUniqueId(), cell);
                return;
            }
            hint(player);
        }

        @Override
        public void hint(Player player) {
            if (!live()) {
                actionBarKey(player, "board.finished");
                return;
            }
            if (counting) {
                actionBarKey(player, "board.starting");
                return;
            }
            UUID turn = current();
            if (turn == null || player.getUniqueId().equals(turn)) {
                actionBarKey(player, "group.bomb-board.turn-hint", "bombs", bombCount());
            } else {
                actionBarKey(player, "board.other-turn", "player", playerName(turn));
            }
        }

        @Override
        protected void onOpen() {
            marquee(Material.RED_CONCRETE, Material.REDSTONE_BLOCK, 0);
            paint();
        }

        @Override
        protected void onClose() {
            arena = null;
        }

        /** The start light: red, then yellow, then green as the round begins. */
        void startLight(int second) {
            switch (second) {
                case 0 -> marquee(Material.RED_CONCRETE, Material.REDSTONE_BLOCK, 0);
                case 1 -> marquee(Material.YELLOW_CONCRETE, Material.OCHRE_FROGLIGHT, 0);
                default -> marquee(Material.LIME_CONCRETE, Material.VERDANT_FROGLIGHT, 0);
            }
        }

        /**
         * The lights of the turn: the colour of the player, racing faster as their clock
         * runs out and red for the last two seconds.
         */
        void turnClock(UUID turn, int ticksLeft) {
            if (isHouse(turn)) {
                marquee(Material.GOLD_BLOCK, Material.OCHRE_FROGLIGHT, 3);
                return;
            }
            if (ticksLeft <= 40) {
                marquee(Material.RED_CONCRETE, Material.REDSTONE_BLOCK, 1);
            } else if (ticksLeft <= 100) {
                marquee(colourOf(turn), Material.SEA_LANTERN, 2);
            } else {
                marquee(colourOf(turn), Material.SEA_LANTERN, 5);
            }
        }

        /**
         * Passes the turn: repaints and takes the player to the board, where every
         * tile is within reach.
         */
        void beginTurn(Player player) {
            paint();
            bring(player);
            player.sendMessage(plugin.messages().componentPlainFor(player,
                    "group.bomb-board.turn-hint", "bombs", bombCount()));
            soundAll(Sound.BLOCK_ANVIL_LAND, 0.6f, 1.2f);
        }

        /**
         * A tile was opened: the colour of its player, or a blast with its shock wave.
         */
        void opened(int cell, UUID playerId, boolean bomb) {
            if (!bomb) {
                flip(cell, 2, Material.WHITE_CONCRETE);
                burst(cell, org.bukkit.Particle.HAPPY_VILLAGER, 8, 0.3, 0.0);
                popText(cell, Text.c(colouredName(playerId)));
                return;
            }
            ending.put(cell, Material.MAGMA_BLOCK);
            flip(cell, 2, Material.WHITE_CONCRETE, Material.RED_CONCRETE);
            burst(cell, org.bukkit.Particle.EXPLOSION_EMITTER, 1, 0.0, 0.0);
            burst(cell, org.bukkit.Particle.LAVA, 14, 0.5, 0.1);
            sound(cell, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.8f);
            popText(cell, Text.c("&c&l\u2620 " + colouredName(playerId)));
            // The shock wave: the hidden tiles round the crater flash orange and settle back.
            for (int near : grid().around(cell)) {
                if (near < size() && !revealed.contains(near)) {
                    later(2, () -> {
                        flip(near, 3, Material.ORANGE_CONCRETE_POWDER);
                        paintCell(near, cellMaterial(near));
                    });
                }
            }
        }

        /**
         * Final frame: every bomb left goes off one by one, the winner's tiles turn to gold
         * and the board stays standing until the finale is over.
         */
        void finish(UUID winner) {
            List<Integer> left = new ArrayList<>();
            for (int bomb : bombs) {
                if (!revealed.contains(bomb)) {
                    left.add(bomb);
                }
            }
            int gap = Math.max(1, Math.min(4, 40 / Math.max(1, left.size())));
            for (int i = 0; i < left.size(); i++) {
                int bomb = left.get(i);
                later(6 + i * gap, () -> {
                    ending.put(bomb, Material.TNT);
                    flip(bomb, 2, Material.ORANGE_CONCRETE);
                    paintCell(bomb, Material.TNT);
                    burst(bomb, org.bukkit.Particle.LARGE_SMOKE, 6, 0.25, 0.02);
                    sound(bomb, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 0.8f, 0.7f);
                });
            }
            int afterBombs = 8 + left.size() * gap;
            if (winner == null) {
                marquee(Material.GRAY_CONCRETE, Material.GRAY_CONCRETE, 0);
            } else {
                marquee(Material.GOLD_BLOCK, Material.OCHRE_FROGLIGHT, 1);
                List<Integer> mine = new ArrayList<>();
                openedBy.forEach((cell, who) -> {
                    if (who.equals(winner) && !bombs.contains(cell)) {
                        mine.add(cell);
                    }
                });
                for (int i = 0; i < mine.size(); i++) {
                    int cell = mine.get(i);
                    later(afterBombs + i * 2, () -> {
                        ending.put(cell, Material.GOLD_BLOCK);
                        flip(cell, 2, Material.YELLOW_CONCRETE);
                        paintCell(cell, Material.GOLD_BLOCK);
                        burst(cell, org.bukkit.Particle.WAX_ON, 6, 0.3, 0.0);
                    });
                }
                int last = mine.isEmpty() ? -1 : mine.get(mine.size() - 1);
                later(afterBombs + mine.size() * 2 + 2, () -> {
                    if (last >= 0) {
                        burst(last, org.bukkit.Particle.TOTEM_OF_UNDYING, 30, 0.5, 0.3);
                        popText(last, Text.c("&6&l\u2605 " + colouredName(winner)));
                    }
                });
            }
            linger();
        }

        /**
         * Paints the board as it stands: hidden tiles on a grey chessboard, the opened ones
         * in the colour of their player or as a crater, and the state of the round above.
         */
        void paint() {
            for (int cell = 0; cell < size(); cell++) {
                paintCell(cell, cellMaterial(cell));
            }
            for (int cell = size(); cell < grid().cellCount(); cell++) {
                paintCell(cell, boardFiller());
            }
            UUID turn = current();
            int exploded = 0;
            for (int cell : revealed) {
                if (bombs.contains(cell)) {
                    exploded++;
                }
            }
            Player reader = turn == null ? null : online(turn);
            status(Text.c(plugin.messages().forSender(reader, "board.bomb-status",
                    "player", turn == null ? "-" : colouredName(turn),
                    "bombs", bombCount() - exploded,
                    "revealed", revealed.size(), "tiles", size(),
                    "alive", alive.size(),
                    "bar", Text.bar(size() <= 0 ? 0 : revealed.size() / (double) size(), 12, "&a█", "&8█"))));
        }

        private Material cellMaterial(int cell) {
            Material ended = ending.get(cell);
            if (ended != null) {
                return ended;
            }
            if (revealed.contains(cell)) {
                return bombs.contains(cell) ? Material.MAGMA_BLOCK : colourOf(openedBy.get(cell));
            }
            return BoardStyle.checker(cell, grid().columns(), boardTile(), Material.GRAY_CONCRETE_POWDER);
        }

        private boolean live() {
            return phase == Phase.IN_GAME && !counting;
        }
    }
}
