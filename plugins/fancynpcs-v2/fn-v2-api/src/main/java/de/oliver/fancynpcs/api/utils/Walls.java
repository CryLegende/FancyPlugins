package de.oliver.fancynpcs.api.utils;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * SkyHand: what walls hide from a player is not sent to him.
 * <p>
 * The server says it: our DivineMC looks through walls for its own entities, and for the boxes plugins give it ({@code HiddenBoxes}, found by
 * name). It answers early enough for an npc to be there before the player turns the corner that hid it, whatever his ping. On a
 * server without it, or with it off, nothing is ever hidden. Any thread.
 */
public final class Walls {

    private static final int[] NONE = new int[0];
    private static final @Nullable Server SERVER = Server.find();

    /** What is watched for a player: the object the server has for him, and the numbers given to it. */
    private record Watched(Object boxes, Set<Integer> ids) {
    }

    private final Plugin plugin;
    private final Map<UUID, Watched> players = new ConcurrentHashMap<>();

    public Walls(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Whether walls hide this from the player. The first time it is asked it is not known yet: it is seen until the server says otherwise.
     *
     * @param box where it is drawn: its smallest corner then its largest, asked once
     */
    public boolean hides(Player player, int id, Supplier<double[]> box) {
        // the clients of Bedrock players are not sent these entities as they are
        if (SERVER == null || player.getUniqueId().getMostSignificantBits() == 0) {
            return false;
        }
        try {
            Object boxes = (Object) SERVER.of.invokeExact(plugin, player);
            if (boxes == null) {
                players.remove(player.getUniqueId());
                return false;
            }
            Watched watched = players.get(player.getUniqueId());
            if (watched == null || watched.boxes != boxes) {
                players.put(player.getUniqueId(), watched = new Watched(boxes, ConcurrentHashMap.newKeySet()));
            }
            if (watched.ids.add(id)) {
                double[] b = box.get();
                SERVER.watch.invokeExact(boxes, id, b[0], b[1], b[2], b[3], b[4], b[5]);
                return false;
            }
            return (boolean) SERVER.isHidden.invokeExact(boxes, id);
        } catch (Throwable e) {
            return false;
        }
    }

    /** It is no longer to be shown to him, or has changed: it is looked at anew the next time it is asked. */
    public void forget(UUID player, int id) {
        Watched watched = players.get(player);
        if (watched != null && watched.ids.remove(id)) {
            try {
                SERVER.forget.invokeExact(watched.boxes, id);
            } catch (Throwable e) {
                // seen, at worst
            }
        }
    }

    /** The same for everyone. */
    public void forget(int id) {
        for (UUID player : players.keySet()) {
            forget(player, id);
        }
    }

    /** He is gone: the server forgets the rest by itself. */
    public void forget(UUID player) {
        players.remove(player);
    }

    /** What became hidden or visible for him since this was last asked. Nearly always nothing, for next to nothing. */
    public int[] changes(Player player) {
        Watched watched = players.get(player.getUniqueId());
        if (watched == null) {
            return NONE;
        }
        try {
            return (int[]) SERVER.takeChanged.invokeExact(watched.boxes);
        } catch (Throwable e) {
            return NONE;
        }
    }

    /** The methods of {@code org.bxteam.divinemc.visibility.HiddenBoxes}, null when the server has none. */
    private record Server(MethodHandle of, MethodHandle watch, MethodHandle forget, MethodHandle isHidden, MethodHandle takeChanged) {

        static @Nullable Server find() {
            try {
                Class<?> boxes = Class.forName("org.bxteam.divinemc.visibility.HiddenBoxes", true, Player.class.getClassLoader());
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> d = double.class;
                return new Server(
                        lookup.findStatic(boxes, "of", MethodType.methodType(boxes, Plugin.class, Player.class))
                                .asType(MethodType.methodType(Object.class, Plugin.class, Player.class)),
                        method(lookup, boxes, "watch", void.class, int.class, d, d, d, d, d, d),
                        method(lookup, boxes, "forget", void.class, int.class),
                        method(lookup, boxes, "isHidden", boolean.class, int.class),
                        method(lookup, boxes, "takeChanged", int[].class));
            } catch (ReflectiveOperationException | LinkageError e) {
                return null;
            }
        }

        private static MethodHandle method(MethodHandles.Lookup lookup, Class<?> boxes, String name, Class<?> returned, Class<?>... asked)
                throws ReflectiveOperationException {
            MethodHandle method = lookup.findVirtual(boxes, name, MethodType.methodType(returned, asked));
            return method.asType(method.type().changeParameterType(0, Object.class));
        }
    }
}
