package com.chagui68.multiversegambling.listener;

import com.chagui68.multiversegambling.MultiverseGamblingPlugin;
import com.chagui68.multiversegambling.games.group.HotBombGame;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * The hot bomb played on its stage: a hit passes the bomb, and while the round runs the
 * stage is closed both ways, so nobody leaves it with the bomb and nobody walks in.
 */
public final class HotBombListener implements Listener {

    private final MultiverseGamblingPlugin plugin;

    public HotBombListener(MultiverseGamblingPlugin plugin) {
        this.plugin = plugin;
    }

    private HotBombGame game() {
        return plugin.games().byId(HotBombGame.ID).orElse(null) instanceof HotBombGame game ? game : null;
    }

    /**
     * Seen even when cancelled: the dealer is a prop, and props refuse every attack.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        HotBombGame game = game();
        if (game != null && game.stageClosed()) {
            game.onHit(event.getPlayer(), event.getAttacked());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()
                && from.getWorld() == to.getWorld()) {
            return;
        }
        if (crossesLock(event.getPlayer(), from, to)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (crossesLock(event.getPlayer(), event.getFrom(), event.getTo())) {
            event.setCancelled(true);
        }
    }

    /**
     * True when the move takes a player of the round off the closed stage, or anybody else
     * onto it; the player is told why they stopped.
     */
    private boolean crossesLock(Player player, Location from, Location to) {
        HotBombGame game = game();
        if (game == null || !game.stageClosed()) {
            return false;
        }
        boolean inside = game.insideStage(from);
        boolean goingIn = game.insideStage(to);
        boolean playing = game.playsOnStage(player.getUniqueId());
        if (playing && inside && !goingIn) {
            player.sendActionBar(plugin.messages().componentPlainFor(player, "group.hot-bomb.locked-in"));
            return true;
        }
        if (!playing && !inside && goingIn) {
            player.sendActionBar(plugin.messages().componentPlainFor(player, "group.hot-bomb.locked-out"));
            return true;
        }
        return false;
    }
}
