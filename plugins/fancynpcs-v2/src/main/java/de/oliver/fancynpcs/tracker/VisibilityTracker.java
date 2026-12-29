package de.oliver.fancynpcs.tracker;

import de.oliver.fancynpcs.FancyNpcs;
import de.oliver.fancynpcs.api.Npc;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class VisibilityTracker implements Runnable {

    private Set<UUID> joinDelayPlayers;

    public VisibilityTracker() {
        this.joinDelayPlayers = new HashSet<>();
        // SkyHand: what walls hide, twenty times a second
        FancyNpcs.getInstance().getNpcThread().scheduleAtFixedRate(this::walls, 0, 50L, TimeUnit.MILLISECONDS);
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (joinDelayPlayers.contains(player.getUniqueId())) {
                continue;
            }

            for (Npc npc : FancyNpcs.getInstance().getNpcManagerImpl().getAllNpcs()) {
                npc.checkAndUpdateVisibility(player);
            }
        }
    }

    /** SkyHand: what walls just hid from a player, or are about to let him see: an npc is there before he turns the corner. */
    private void walls() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            int[] changes = Npc.WALLS.changes(player);
            if (changes.length == 0) {
                continue;
            }
            for (Npc npc : FancyNpcs.getInstance().getNpcManagerImpl().getAllNpcs()) {
                for (int id : changes) {
                    if (id == npc.getWallId()) {
                        npc.checkAndUpdateVisibility(player);
                    }
                }
            }
        }
    }

    public void addJoinDelayPlayer(UUID player) {
        joinDelayPlayers.add(player);
    }

    public void removeJoinDelayPlayer(UUID player) {
        joinDelayPlayers.remove(player);
    }
}
