package de.oliver.fancynpcs.skins;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.oliver.fancynpcs.api.skins.SkinData;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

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

    /**
     * Do two skins look the same? Mojang signs a skin again at every login, with a new date and signature: only the image,
     * the model and the cape count.
     */
    public static boolean isSameLook(SkinData a, SkinData b) {
        if (a.equals(b)) {
            return true;
        }
        if (!a.getIdentifier().equals(b.getIdentifier()) || a.getVariant() != b.getVariant() || !a.hasTexture() || !b.hasTexture()) {
            return false;
        }
        try {
            return textures(a).equals(textures(b));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static JsonObject textures(SkinData skin) {
        String json = new String(Base64.getDecoder().decode(skin.getTextureValue()), StandardCharsets.UTF_8);
        return JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("textures");
    }
}
