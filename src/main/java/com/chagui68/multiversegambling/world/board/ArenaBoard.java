package com.chagui68.multiversegambling.world.board;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.world.CasinoLayout;
import com.chagui68.multiversegambling.world.anim.ArenaStage;
import com.chagui68.multiversegambling.world.anim.BlockPaint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/**
 * A round being played on the blocks of one arena.
 *
 * <p>The world builder leaves a board of resting tiles standing in the arena; during a
 * round the game paints its state over it and the clicks on those blocks are the
 * input. Only one board per game can be live at a time, so two simultaneous rounds of
 * the same solo game never fight over the same arena: the second one falls back to its
 * menu instead.</p>
 *
 * <p>Everything painted is put back exactly as it was when the board closes, and a
 * finished board is left standing for a moment so the result can be seen.</p>
 *
 * <p>A board also has its own clock and a small kit of effects, all of them made of
 * blocks first: a frame of lights chasing round it ({@link #marquee}), tiles that flip
 * through a few blocks before showing what they hide ({@link #flip}), steps run a few ticks
 * later ({@link #later}), and a pinch of particles, sounds and floating text above a tile.
 * The effects never decide anything: the round is settled before they start.</p>
 */
public abstract class ArenaBoard {

    /**
     * Ticks a finished board stays standing after the result.
     */
    private static final int LINGER_TICKS = 25;

    /**
     * Blocks a player can walk away from the board before the round is abandoned.
     */
    private static final double ABANDON_DISTANCE = 48.0;

    /**
     * Live board of each game, keyed by game id.
     */
    private static final Map<String, ArenaBoard> ACTIVE = new HashMap<>();

    private final MultiverseGamblingPlugin plugin;
    private final String gameId;
    private final ArenaStage stage;
    private final BoardGrid grid;
    private final BlockPaint paint;
    private org.bukkit.entity.TextDisplay status;
    private boolean open;
    private boolean lingering;
    private boolean closed;

    /** One effect step waiting for its tick. */
    private record Step(int due, Runnable run) {
    }

    private final List<Step> steps = new ArrayList<>();
    /** Tick a flipping tile is busy until, by cell. */
    private final Map<Integer, Integer> flipping = new HashMap<>();
    /** What the game painted on a flipping tile, shown when the flip ends. */
    private final Map<Integer, Material> held = new HashMap<>();
    /** Floating text and icons over the tiles, removed with the board. */
    private final List<Display> floating = new ArrayList<>();
    private final Map<Integer, ItemDisplay> icons = new HashMap<>();
    private BukkitTask clock;
    private int age;
    private Material marqueeBody;
    private Material marqueeBulb;
    private int marqueeSpeed;
    private int marqueeShift;
    private boolean marqueeDirty;

    protected ArenaBoard(MultiverseGamblingPlugin plugin, String gameId, ArenaStage stage, BoardGrid grid) {
        this.plugin = plugin;
        this.gameId = gameId;
        this.stage = stage;
        this.grid = grid;
        this.paint = new BlockPaint(stage.world());
    }

    /**
     * Takes the arena for this game.
     *
     * <p>The only board that can be taken over is one left standing after a result;
     * a live round of the same game keeps the arena, and the newcomer falls back to its
     * menu.</p>
     *
     * @return false when a live round of the same game is already on it, in which case
     * nothing was painted
     */
    public final boolean open() {
        if (open || !grid.fitsIn(CasinoLayout.ARENA_RADIUS)) {
            return false;
        }
        ArenaBoard standing = ACTIVE.get(gameId);
        if (standing != null) {
            // A board left standing after a result can be taken over; a live round cannot.
            if (!standing.lingering) {
                return false;
            }
            standing.close();
        }
        ACTIVE.put(gameId, this);
        open = true;
        try {
            stage.load();
            // A board never lands on the leftovers of an older one.
            stage.sweep();
            onOpen();
        } catch (RuntimeException error) {
            close();
            throw error;
        }
        if (plugin.isEnabled()) {
            clock = plugin.getServer().getScheduler().runTaskTimer(plugin, this::animate, 1L, 1L);
        }
        return true;
    }

    /**
     * Clears the board and puts every block back.
     */
    public final void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
        steps.clear();
        try {
            onClose();
        } finally {
            com.chagui68.multiversegambling.world.anim.Props.remove(status);
            status = null;
            for (Display display : floating) {
                com.chagui68.multiversegambling.world.anim.Props.remove(display);
            }
            floating.clear();
            icons.clear();
            paint.restore();
            if (ACTIVE.get(gameId) == this) {
                ACTIVE.remove(gameId);
            }
        }
    }

    /**
     * Leaves the board standing after the result, then clears it. Used when a round
     * finishes: the last frame is worth looking at.
     */
    public final void linger() {
        if (closed || lingering) {
            return;
        }
        lingering = true;
        if (!plugin.isEnabled()) {
            close();
            return;
        }
        // A finale still playing (a chain of bombs, a wave of gold) is seen to the end.
        int finale = 0;
        for (Step step : steps) {
            finale = Math.max(finale, step.due() - age);
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, this::close, Math.max(LINGER_TICKS, finale + 20));
    }

    /**
     * Takes down every board still standing. Called when the plug-in stops, because
     * the delayed cleanup of a lingering board never gets to run then.
     */
    public static void clearAll() {
        // One board that cannot be cleared must not leave the next arena reserved with
        // its blocks painted, so each is closed on its own.
        for (ArenaBoard board : new ArrayList<>(ACTIVE.values())) {
            try {
                board.close();
            } catch (RuntimeException error) {
                board.plugin.getLogger().severe("Could not clear the " + board.gameId
                        + " board: " + error);
            }
        }
        ACTIVE.clear();
    }

    /**
     * Live board of a game, or {@code null} when nobody is playing on its arena.
     */
    public static ArenaBoard of(String gameId) {
        return ACTIVE.get(gameId);
    }

    public final String gameId() {
        return gameId;
    }

    public final ArenaStage stage() {
        return stage;
    }

    public final BoardGrid grid() {
        return grid;
    }

    /**
     * Cell of the board a block belongs to, or {@code -1} when it is not one of its
     * tiles.
     */
    public final int cellAt(Block block) {
        if (block.getWorld() != stage.world() || block.getY() != stage.floorY() + 1) {
            return -1;
        }
        return grid.indexAt(block.getX() - stage.arena().centerX(),
                block.getZ() - stage.arena().centerZ());
    }

    /**
     * True when the block sits exactly on that offset of the board.
     */
    protected final boolean isAt(Block block, int dx, int dy, int dz) {
        return block.getWorld() == stage.world()
                && block.getY() == stage.floorY() + 1 + dy
                && block.getX() == stage.arena().centerX() + dx
                && block.getZ() == stage.arena().centerZ() + dz;
    }

    /**
     * True when the player has walked far enough from the arena for the round to count
     * as abandoned, which is the board's way of closing the menu.
     */
    public final boolean abandoned(Player player) {
        Location where = player.getLocation();
        if (where.getWorld() != stage.world()) {
            return true;
        }
        Location middle = stage.center();
        double dx = where.getX() - middle.getX();
        double dz = where.getZ() - middle.getZ();
        return dx * dx + dz * dz > ABANDON_DISTANCE * ABANDON_DISTANCE;
    }

    /**
     * Places the player on top of the board, in the middle, so every tile is within
     * reach. Only moves anybody when {@code world.animations.teleport-players} is on.
     */
    public final void bring(Player player) {
        if (player == null || !plugin.config().worldAnimationsTeleport()) {
            return;
        }
        stage.load();
        player.setFallDistance(0.0f);
        player.teleport(playSpot());
    }

    /**
     * Standing spot in the middle of the board, looking at it.
     */
    public final Location playSpot() {
        Location spot = stage.at(0, 1, 0);
        spot.setYaw(180.0f);
        spot.setPitch(30.0f);
        return spot;
    }

    /**
     * A floating sign over the board with the state of the round: what is at stake,
     * what the next pick pays. Created on first use, removed with the board.
     */
    protected final void status(net.kyori.adventure.text.Component text) {
        if (closed) {
            return;
        }
        if (status == null || !status.isValid()) {
            org.bukkit.Location spot = stage.at(0, 3.2, grid.originZ() - 1.5);
            status = stage.world().spawn(spot, org.bukkit.entity.TextDisplay.class, display -> {
                com.chagui68.multiversegambling.world.anim.Props.mark(display);
                display.setBrightness(com.chagui68.multiversegambling.world.anim.Props.FULL_BRIGHT);
                display.setBillboard(org.bukkit.entity.Display.Billboard.VERTICAL);
                display.setBackgroundColor(org.bukkit.Color.fromARGB(160, 0, 0, 0));
                display.setLineWidth(300);
                display.setTransformation(com.chagui68.multiversegambling.world.anim.Props.scaled(1.4f));
            });
        }
        status.text(text);
    }

    /**
     * Paints one cell of the grid, relative to the middle of the arena. A tile that is
     * still flipping keeps its animation and shows this block when the flip ends.
     */
    protected final void paintCell(int cell, Material material) {
        if (cell < 0 || cell >= grid.cellCount()) {
            return;
        }
        if (flipping.containsKey(cell)) {
            held.put(cell, material);
            return;
        }
        paintAt(grid.dx(cell), 0, grid.dz(cell), material);
    }

    // ------------------------------------------------------------------ effects

    /** Ticks since the board opened. */
    protected final int age() {
        return age;
    }

    private void animate() {
        if (closed) {
            return;
        }
        age++;
        List<Step> due = new ArrayList<>();
        steps.removeIf(step -> {
            if (step.due() <= age) {
                due.add(step);
                return true;
            }
            return false;
        });
        try {
            for (Step step : due) {
                step.run().run();
            }
            paintMarquee();
            if (age % 20 == 0 && !icons.isEmpty()) {
                turnIcons();
            }
            onAnimate(age);
        } catch (RuntimeException error) {
            // A broken flourish must not take the round down: the board just stops moving.
            plugin.getLogger().warning("The " + gameId + " board stopped animating: " + error);
            if (clock != null) {
                clock.cancel();
                clock = null;
            }
        }
    }

    /**
     * Runs a step that many ticks from now, unless the board is gone by then.
     */
    protected final void later(int ticks, Runnable step) {
        if (closed) {
            return;
        }
        if (ticks <= 0 || clock == null) {
            step.run();
            return;
        }
        steps.add(new Step(age + ticks, step));
    }

    /**
     * Turns a tile over: it shows each block for {@code ticksPerFrame} ticks and then
     * whatever the game painted on it meanwhile (or the last frame).
     */
    protected final void flip(int cell, int ticksPerFrame, Material... frames) {
        if (cell < 0 || cell >= grid.cellCount() || frames.length == 0) {
            return;
        }
        int dx = grid.dx(cell);
        int dz = grid.dz(cell);
        flipping.put(cell, age + frames.length * ticksPerFrame);
        for (int frame = 0; frame < frames.length; frame++) {
            Material material = frames[frame];
            later(frame * ticksPerFrame, () -> paintAt(dx, 0, dz, material));
        }
        later(frames.length * ticksPerFrame, () -> {
            flipping.remove(cell);
            Material last = held.remove(cell);
            if (last != null) {
                paintAt(dx, 0, dz, last);
            }
        });
    }

    /**
     * Lights round the board: blocks of {@code body} with a bulb every third block,
     * stepping round the frame every {@code speed} ticks ({@code 0} keeps them still).
     * Blocks the game uses as buttons ({@link #reserved}) are left alone.
     */
    protected final void marquee(Material body, Material bulb, int speed) {
        if (body == marqueeBody && bulb == marqueeBulb && speed == marqueeSpeed) {
            return;
        }
        marqueeBody = body;
        marqueeBulb = bulb;
        marqueeSpeed = Math.max(0, speed);
        marqueeDirty = true;
        paintMarquee();
    }

    private void paintMarquee() {
        if (marqueeBody == null) {
            return;
        }
        boolean step = marqueeSpeed > 0 && age % marqueeSpeed == 0;
        if (!step && !marqueeDirty) {
            return;
        }
        if (step) {
            marqueeShift++;
        }
        marqueeDirty = false;
        int[][] ring = grid.ring();
        for (int index = 0; index < ring.length; index++) {
            int dx = ring[index][0];
            int dz = ring[index][1];
            if (!reserved(dx, dz)) {
                paintAt(dx, 0, dz, Math.floorMod(index - marqueeShift, 3) == 0 ? marqueeBulb : marqueeBody);
            }
        }
    }

    /**
     * True for a block of the frame the game uses for something else (a cashier, a
     * counter), which the lights never paint over.
     */
    protected boolean reserved(int dx, int dz) {
        return false;
    }

    /** Top of a tile, where its effects appear. */
    protected final Location above(int cell, double height) {
        return stage.at(grid.dx(cell), 1.0 + height, grid.dz(cell));
    }

    /** A puff of particles on a tile. */
    protected final void burst(int cell, Particle particle, int count, double spread, double speed) {
        stage.world().spawnParticle(particle, above(cell, 0.2), count, spread, 0.15, spread, speed);
    }

    /** A sound from a tile, heard by everybody round the board. */
    protected final void sound(int cell, Sound sound, float volume, float pitch) {
        stage.world().playSound(above(cell, 0.0), sound, volume, pitch);
    }

    /**
     * A line that rises from a tile and fades: what a pick paid, a name, a warning.
     */
    protected final void popText(int cell, Component text) {
        if (closed) {
            return;
        }
        TextDisplay display = stage.world().spawn(above(cell, 0.4), TextDisplay.class, spawned -> {
            com.chagui68.multiversegambling.world.anim.Props.mark(spawned);
            spawned.setBrightness(com.chagui68.multiversegambling.world.anim.Props.FULL_BRIGHT);
            spawned.setBillboard(Display.Billboard.CENTER);
            spawned.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));
            spawned.setShadowed(true);
            spawned.setTransformation(com.chagui68.multiversegambling.world.anim.Props.scaled(1.3f));
            spawned.setTeleportDuration(30);
            spawned.text(text);
        });
        floating.add(display);
        later(1, () -> display.teleport(above(cell, 1.6)));
        later(32, () -> {
            floating.remove(display);
            com.chagui68.multiversegambling.world.anim.Props.remove(display);
        });
    }

    /**
     * An item floating and turning slowly over a tile, so its symbol reads from anywhere;
     * {@code null} takes it away.
     */
    protected final void icon(int cell, ItemStack item) {
        ItemDisplay old = icons.remove(cell);
        if (old != null) {
            floating.remove(old);
            com.chagui68.multiversegambling.world.anim.Props.remove(old);
        }
        if (item == null || closed) {
            return;
        }
        ItemDisplay display = stage.world().spawn(above(cell, 0.55), ItemDisplay.class, spawned -> {
            com.chagui68.multiversegambling.world.anim.Props.mark(spawned);
            spawned.setBrightness(com.chagui68.multiversegambling.world.anim.Props.FULL_BRIGHT);
            spawned.setItemStack(item);
            spawned.setTransformation(com.chagui68.multiversegambling.world.anim.Props.scaled(0.6f));
            spawned.setInterpolationDuration(20);
        });
        icons.put(cell, display);
        floating.add(display);
    }

    /** Turns the floating icons a quarter turn every second. */
    private void turnIcons() {
        float angle = (float) (Math.PI / 2 * (age / 20));
        for (ItemDisplay display : icons.values()) {
            if (display.isValid()) {
                display.setInterpolationDelay(0);
                display.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(),
                        new org.joml.Quaternionf().rotateY(angle), new org.joml.Vector3f(0.6f, 0.6f, 0.6f),
                        new org.joml.Quaternionf()));
            }
        }
    }

    /**
     * Every tick of the board's clock, after the steps that were due.
     */
    protected void onAnimate(int age) {
    }

    /**
     * Paints one block relative to the middle of the arena: {@code dy = 0} is the layer
     * of the board itself.
     */
    protected final void paintAt(int dx, int dy, int dz, Material material) {
        paint.set(stage.arena().centerX() + dx, stage.floorY() + 1 + dy,
                stage.arena().centerZ() + dz, material);
    }

    /**
     * True when that player is the one who can click the board right now.
     */
    public abstract boolean accepts(Player player);

    /**
     * Handles a click on one of the arena blocks.
     *
     * @param cell cell of the grid, or {@code -1} when the block is not a tile
     */
    public abstract void click(Player player, Block block, int cell);

    /**
     * Answers a click from somebody who cannot play right now.
     */
    public void hint(Player player) {
    }

    /**
     * First paint of the round.
     */
    protected void onOpen() {
    }

    /**
     * Board about to be cleared: reset whatever state the board owned.
     */
    protected void onClose() {
    }
}
