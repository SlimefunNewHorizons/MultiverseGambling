package com.chagui68.multiversegambling.world.anim;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.util.Text;

import java.util.ArrayList;
import java.util.List;

import io.papermc.paper.entity.LookAnchor;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * The hot bomb: a huge block of TNT on a podium that throbs faster and faster as its fuse
 * burns down, sparks running along the fuse, and a small TNT floating over the head of
 * whoever is holding the bomb right now, flying to the next player when it is passed.
 *
 * <p>The fuse is the suspense of the game made visible: the round is decided by a roll on
 * every tick, so the fuse only shows how much of the drawn time is left. When it goes off
 * the bomb bursts in a flash and grows back on the podium a moment later for the next
 * round of passes.</p>
 *
 * <p>When the round is played by hitting (the players stand on the stage), the edge of the
 * closed zone glows red, and against the house a dealer walks the stage: it goes up to the
 * player and hits them to pass the bomb, and is hit back the same way.</p>
 */
public final class BombShow extends ArenaShow {

    /** Pieces of fuse at full length. */
    private static final int FUSE = 12;
    private static final float BOMB_Y = 2.35f;
    private static final float BOMB = 1.9f;
    /** Ticks the podium stays empty after a blast. */
    private static final int REBUILD_TICKS = 18;
    /** How far from the middle the dealer keeps when walking round the podium. */
    private static final double PODIUM_CLEARANCE = 2.4;
    /** Dots of the red ring that marks the closed zone. */
    private static final int RING_DOTS = 56;

    private final List<BlockDisplay> fuse = new ArrayList<>();
    private Location anchor;
    private ItemDisplay bomb;
    private ItemDisplay carried;
    private TextDisplay holderLabel;
    private LivingEntity holder;
    private String holderName = "";
    private Mannequin dealer;
    /** Radius of the closed zone painted on the stage, or below zero when it is open. */
    private double lockRadius = -1;
    private double ratio = 1.0;
    private int shownFuse = FUSE;
    private int age;
    private int blastAge = -1;
    private boolean swollen;
    private int nextPulse;

    public BombShow(MultiverseGamblingPlugin plugin, ArenaStage stage, int ticks) {
        super(plugin, stage, ticks);
    }

    @Override
    protected void onStart() {
        anchor = local(0, 0, 0);
        block(anchor, Material.POLISHED_BLACKSTONE_BRICKS, Props.box(new Vector3f(0, 0.45f, 0), new Vector3f(3.0f, 0.9f, 3.0f)));
        block(anchor, Material.POLISHED_BLACKSTONE_BRICKS, Props.box(new Vector3f(0, 0.45f, 0), Props.yaw(Math.PI / 4),
                new Vector3f(3.0f, 0.9f, 3.0f)));
        block(anchor, Material.RED_CONCRETE, Props.box(new Vector3f(0, 0.95f, 0), new Vector3f(3.2f, 0.12f, 3.2f)));
        block(anchor, Material.POLISHED_DEEPSLATE, Props.box(new Vector3f(0, 0.06f, 0), new Vector3f(6.0f, 0.12f, 6.0f)));
        // Hazard stripes round the podium.
        for (int i = 0; i < 16; i++) {
            double angle = WheelMath.TAU * i / 16;
            Vector3f spot = new Vector3f((float) WheelMath.x(angle, 2.6), 0.14f, (float) WheelMath.z(angle, 2.6));
            block(anchor, i % 2 == 0 ? Material.YELLOW_CONCRETE : Material.BLACK_CONCRETE,
                    Props.box(spot, Props.yaw(angle), new Vector3f(0.9f, 0.06f, 0.4f)));
        }
        bomb = item(anchor, Material.TNT, bombPose(BOMB));
        for (int piece = 0; piece < FUSE; piece++) {
            fuse.add(block(anchor, piece == 0 ? Material.GRAY_CONCRETE : Material.BROWN_CONCRETE, fusePose(piece)));
        }
        holderLabel = text(local(0, BOMB_Y + 3.4, 0), Text.c(""), Props.scaled(1.4f), Display.Billboard.VERTICAL);
        holderLabel.setBackgroundColor(Props.argb(120, 0, 0, 0));
        playSound(Sound.ENTITY_TNT_PRIMED, 1.0f, 0.8f);
    }

    /** Shortens the fuse: {@code ratio} is the share of the drawn time that is left. */
    public void burn(double ratio) {
        this.ratio = Math.max(0, Math.min(1, ratio));
        if (blastAge >= 0 && age - blastAge >= REBUILD_TICKS) {
            rebuild();
        }
        int length = (int) Math.ceil(this.ratio * FUSE);
        if (length == shownFuse || blastAge >= 0) {
            return;
        }
        for (int piece = 0; piece < fuse.size(); piece++) {
            BlockDisplay part = fuse.get(piece);
            if (part.isValid()) {
                float size = piece < length ? 1.0f : 0.0f;
                Props.animate(part, fusePose(piece, size), 2);
            }
        }
        shownFuse = length;
    }

    /** The bomb is in somebody else's hands now. */
    public void holder(Player player) {
        holder(player, player == null ? "" : player.getName());
    }

    /**
     * The bomb is in somebody else's hands now: a player or the dealer. With {@code null}
     * (the house without a dealer) the small bomb waits over the podium.
     */
    public void holder(LivingEntity player, String name) {
        this.holder = player;
        this.holderName = name == null ? "" : name;
        if (holderLabel != null && holderLabel.isValid()) {
            holderLabel.text(Text.c(name == null || name.isEmpty() ? "" : "&c☠ &f&l" + name));
        }
        if (carried == null || !carried.isValid()) {
            carried = spawn(overHead(player), ItemDisplay.class, display -> {
                display.setItemStack(new org.bukkit.inventory.ItemStack(Material.TNT));
                display.setTransformation(Props.scaled(0.7f));
                display.setTeleportDuration(2);
            });
        } else {
            // A quick throw to the next holder.
            carried.setTeleportDuration(6);
            carried.teleport(overHead(player));
            later(6, () -> {
                if (carried != null && carried.isValid()) {
                    carried.setTeleportDuration(2);
                }
            });
        }
        playSound(Sound.ENTITY_SNOWBALL_THROW, 0.8f, 0.8f);
    }

    /** It went off on whoever was holding it. */
    public void blast() {
        blastAge = age;
        Props.animate(bomb, bombPose(BOMB * 1.9f), 3);
        later(3, () -> Props.animate(bomb, bombPose(0.0f), 2));
        for (int piece = 0; piece < fuse.size(); piece++) {
            Props.animate(fuse.get(piece), fusePose(piece, 0.0f), 2);
        }
        particles(Particle.EXPLOSION_EMITTER, 0, BOMB_Y, 0, 1, 0.0, 0.0);
        particles(Particle.LAVA, 0, BOMB_Y, 0, 25, 0.8, 0.2);
        particles(Particle.LARGE_SMOKE, 0, BOMB_Y, 0, 40, 1.2, 0.05);
        if (holder != null && holder.isValid()) {
            holder.getWorld().spawnParticle(Particle.EXPLOSION, holder.getLocation().add(0, 1, 0), 3, 0.3, 0.3, 0.3, 0);
        }
        if (carried != null && carried.isValid()) {
            discard(carried);
            carried = null;
        }
        shownFuse = 0;
        playSound(Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.9f);
    }

    private void rebuild() {
        blastAge = -1;
        Props.animate(bomb, bombPose(BOMB), 6);
        shownFuse = -1;
        burn(ratio);
        if (holderLabel != null && holderLabel.isValid() && holder != null) {
            holder(holder, holderName);
        }
        playSound(Sound.ENTITY_TNT_PRIMED, 0.9f, 1.2f);
    }

    @Override
    protected void onAnimate(int age) {
        this.age = age;
        if (lockRadius > 0 && age % 8 == 0) {
            for (int dot = 0; dot < RING_DOTS; dot++) {
                double angle = WheelMath.TAU * dot / RING_DOTS;
                dust(Color.RED, WheelMath.x(angle, lockRadius), 0.2, WheelMath.z(angle, lockRadius), 1, 0.0, 1.6f);
            }
        }
        if (blastAge >= 0) {
            if (age - blastAge >= REBUILD_TICKS + 20) {
                // The game stopped burning the fuse (the round is over): grow back anyway.
                rebuild();
            }
            return;
        }
        // The bomb throbs, faster as the fuse gets shorter.
        if (age >= nextPulse) {
            int half = (int) Math.max(2, Math.round(2 + 9 * ratio));
            swollen = !swollen;
            Props.animate(bomb, bombPose(swollen ? BOMB * 1.12f : BOMB), half);
            nextPulse = age + half;
            if (swollen && ratio < 0.35) {
                playSound(Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 0.6f, 1.6f);
            }
        }
        if (age % 2 == 0 && shownFuse > 0) {
            Vector3f tip = fusePoint(Math.max(0, shownFuse - 1));
            particles(Particle.FLAME, tip.x, tip.y + 0.1, tip.z, 1, 0.02, 0.01);
            particles(Particle.ELECTRIC_SPARK, tip.x, tip.y + 0.1, tip.z, 2, 0.06, 0.05);
            particles(Particle.SMOKE, tip.x, tip.y + 0.2, tip.z, 1, 0.02, 0.01);
        }
        if (carried != null && carried.isValid() && holder != null && holder.isValid()
                && carried.getTeleportDuration() <= 2) {
            carried.teleport(overHead(holder));
        }
    }

    /**
     * Paints the edge of the closed zone round the middle of the stage; a radius below zero
     * opens it again.
     */
    public void lockRing(double radius) {
        this.lockRadius = radius;
    }

    // ------------------------------------------------------------------ dealer

    /**
     * Puts the house on the stage: a dealer standing at {@code home}.
     */
    public Mannequin spawnDealer(Location home, Component name, Component title) {
        dealer = spawn(home, Mannequin.class, npc -> {
            npc.customName(name);
            npc.setCustomNameVisible(true);
            npc.setDescription(title);
            npc.setImmovable(true);
            npc.setInvulnerable(true);
            npc.setSilent(true);
        });
        return dealer;
    }

    /** The dealer of a duel against the house, or {@code null}. */
    public Mannequin dealer() {
        return dealer != null && dealer.isValid() ? dealer : null;
    }

    /**
     * Walks the dealer one step towards a spot, round the podium rather than through it,
     * looking at where it goes.
     *
     * @return true once it stands within {@code reach} blocks of the spot
     */
    public boolean walkDealer(Location target, double speed, double reach) {
        Mannequin npc = dealer();
        if (npc == null) {
            return false;
        }
        Location at = npc.getLocation();
        Location middle = stage().center();
        double ax = at.getX() - middle.getX();
        double az = at.getZ() - middle.getZ();
        double tx = target.getX() - middle.getX();
        double tz = target.getZ() - middle.getZ();
        double distance = Math.hypot(tx - ax, tz - az);
        if (distance <= reach) {
            npc.lookAt(target.getX(), target.getY() + 1.5, target.getZ(), LookAnchor.EYES);
            return true;
        }
        double x;
        double z;
        double radius = Math.max(Math.hypot(ax, az), PODIUM_CLEARANCE);
        double turn = WheelMath.normalize(Math.atan2(tx, tz) - Math.atan2(ax, az));
        if (turn > Math.PI) {
            turn -= WheelMath.TAU;
        }
        if (crossesPodium(ax, az, tx, tz) && Math.abs(turn) > 0.05) {
            // The podium is in the way: walk round it towards the side of the target.
            double angle = Math.atan2(ax, az) + Math.copySign(Math.min(Math.abs(turn), speed / radius), turn);
            x = Math.sin(angle) * radius;
            z = Math.cos(angle) * radius;
        } else {
            double step = Math.min(speed, distance - reach);
            x = ax + (tx - ax) / distance * step;
            z = az + (tz - az) / distance * step;
        }
        npc.teleport(new Location(at.getWorld(), middle.getX() + x, stage().floorY() + 1, middle.getZ() + z));
        npc.lookAt(target.getX(), target.getY() + 1.5, target.getZ(), LookAnchor.EYES);
        return false;
    }

    /**
     * True when the straight walk from one point to the other passes through the podium.
     */
    static boolean crossesPodium(double ax, double az, double tx, double tz) {
        double dx = tx - ax;
        double dz = tz - az;
        double length = dx * dx + dz * dz;
        if (length < 1e-9) {
            return false;
        }
        double t = Math.max(0, Math.min(1, -(ax * dx + az * dz) / length));
        return Math.hypot(ax + t * dx, az + t * dz) < PODIUM_CLEARANCE;
    }

    /**
     * The dealer hits the player: it swings, the player flinches and is pushed back, and
     * the hit is heard.
     */
    public void dealerHits(Player target) {
        Mannequin npc = dealer();
        if (npc == null || target == null) {
            return;
        }
        npc.swingMainHand();
        Vector push = target.getLocation().toVector().subtract(npc.getLocation().toVector()).setY(0);
        if (push.lengthSquared() < 1e-6) {
            push = new Vector(0, 0, 1);
        }
        push.normalize();
        // The flinch is drawn from where the hit came, relative to where the player looks.
        float from = (float) Math.toDegrees(Math.atan2(push.getX(), -push.getZ())) - target.getYaw();
        target.setVelocity(push.clone().multiply(0.45).setY(0.32));
        target.playHurtAnimation(from);
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.0f, 1.0f);
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.8f, 1.0f);
    }

    /**
     * The player hit the dealer: it flinches like anybody would.
     */
    public void dealerHurt() {
        Mannequin npc = dealer();
        if (npc != null) {
            npc.playHurtAnimation(0);
            npc.getWorld().playSound(npc.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1.0f, 1.0f);
        }
    }

    private Location overHead(LivingEntity player) {
        if (player == null || !player.isValid()) {
            return local(0, BOMB_Y + BOMB + 1.6, 0);
        }
        return player.getLocation().add(0, player.getHeight() + 0.6, 0);
    }

    private Transformation bombPose(float size) {
        return Props.centred(new Vector3f(0, BOMB_Y, 0), Props.none(), new Vector3f(size, size, size));
    }

    private Transformation fusePose(int piece) {
        return fusePose(piece, 1.0f);
    }

    private Transformation fusePose(int piece, float size) {
        float side = 0.16f * size;
        return Props.box(fusePoint(piece), new Vector3f(side, side, side));
    }

    /**
     * The fuse leaves the top of the bomb and curls up and to the right.
     */
    private static Vector3f fusePoint(int piece) {
        double s = piece / (double) (FUSE - 1);
        float x = (float) (0.1 + 1.3 * s);
        float y = (float) (BOMB_Y + BOMB / 2 + 0.05 + 1.0 * Math.sin(s * Math.PI * 0.85));
        return new Vector3f(x, y, 0);
    }
}
