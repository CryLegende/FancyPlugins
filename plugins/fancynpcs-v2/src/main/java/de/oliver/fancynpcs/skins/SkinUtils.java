package de.oliver.fancynpcs.skins;

public class SkinUtils {

    public static boolean isPlaceholder(String identifier) {
        return (identifier.startsWith("%") && identifier.endsWith("%")) || (identifier.startsWith("{") && identifier.endsWith("}"));
    }

    public static boolean isUUID(String identifier) {
        return identifier.length() == 36 && identifier.contains("-");
    }

    /** Address of a Mojang texture: its name is the hash of the image, so it always gives the same skin. */
    public static boolean isTexture(String identifier) {
        return identifier.startsWith("https://textures.minecraft.net/texture/") || identifier.startsWith("http://textures.minecraft.net/texture/");
    }

    public static boolean isURL(String identifier) {
        return identifier.startsWith("http://") || identifier.startsWith("https://");
    }

    public static boolean isFile(String identifier) {
        return !isURL(identifier) && identifier.split("\\.").length > 1;
    }

    public static boolean isUsername(String identifier) {
        return !identifier.isEmpty() && !isUUID(identifier) && !isURL(identifier) && !isFile(identifier);
    }
}
