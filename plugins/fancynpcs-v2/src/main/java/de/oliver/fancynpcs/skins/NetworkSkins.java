package de.oliver.fancynpcs.skins;

import de.oliver.fancynpcs.api.skins.SkinData;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Skins of the network's own players, taken from SHSkins (in memory, already signed), and the list of players that
 * have no skin at all so nothing is asked for them again. SHSkins is optional and looked up by name: paper plugins
 * do not share their classes.
 */
public final class NetworkSkins {

    private static final String PLUGIN = "SHSkins";
    /** A failed answer (network, Mojang down) is asked again after this time. */
    private static final long RETRY_MILLIS = 60 * 60 * 1000L;

    private static final Map<String, Long> MISSING = new ConcurrentHashMap<>();
    private static volatile Api api;

    private NetworkSkins() {
    }

    private record Api(Plugin plugin, MethodHandle byName, MethodHandle byId, MethodHandle value, MethodHandle signature) {
    }

    public static SkinData byName(String name, SkinData.SkinVariant variant) {
        return find(name, null, variant);
    }

    public static SkinData byId(UUID id, SkinData.SkinVariant variant) {
        return find(id.toString(), id, variant);
    }

    /** The skin a player of the network wears now, or null when the identifier is not a known player's name or uuid. */
    public static SkinData current(String identifier, SkinData.SkinVariant variant) {
        try {
            return SkinUtils.isUUID(identifier) ? byId(UUID.fromString(identifier), variant)
                    : SkinUtils.isUsername(identifier) ? byName(identifier, variant) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static SkinData find(String identifier, UUID id, SkinData.SkinVariant variant) {
        try {
            Api a = api();
            if (a == null) {
                return null;
            }
            Optional<?> found = (Optional<?>) (id == null ? a.byName().invoke(identifier) : a.byId().invoke(id));
            if (found.isEmpty()) {
                return null;
            }
            SkinData skin = new SkinData(identifier, variant, (String) a.value().invoke(found.get()),
                    (String) a.signature().invoke(found.get()));
            return skin.hasTexture() ? skin : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Api api() throws ReflectiveOperationException {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(PLUGIN);
        if (plugin == null || !plugin.isEnabled()) {
            return null;
        }
        Api a = api;
        if (a == null || a.plugin() != plugin) {
            ClassLoader loader = plugin.getClass().getClassLoader();
            Class<?> source = Class.forName("org.Cry_Legende.sHSkins.api.SHSkinsAPI", true, loader);
            Class<?> data = Class.forName("org.Cry_Legende.sHSkins.model.SkinData", true, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            a = new Api(plugin,
                    lookup.findStatic(source, "getSkin", MethodType.methodType(Optional.class, String.class)),
                    lookup.findStatic(source, "getSkin", MethodType.methodType(Optional.class, UUID.class)),
                    lookup.findVirtual(data, "value", MethodType.methodType(String.class)),
                    lookup.findVirtual(data, "signature", MethodType.methodType(String.class)));
            api = a;
        }
        return a;
    }

    /** Offline-mode uuids (version 3) are made from the name: Mojang never knows them. */
    public static boolean isOffline(UUID id) {
        return id.version() == 3;
    }

    public static boolean isMissing(String identifier) {
        Long until = MISSING.get(identifier);
        if (until == null) {
            return false;
        }
        if (until < System.currentTimeMillis()) {
            MISSING.remove(identifier);
            return false;
        }
        return true;
    }

    /** @param forGood the account does not exist: not asked again until the next restart */
    public static void missing(String identifier, boolean forGood) {
        MISSING.put(identifier, forGood ? Long.MAX_VALUE : System.currentTimeMillis() + RETRY_MILLIS);
    }
}
