package org.kingdomfoxes.ralle.cosmetics;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Fixed client rendering recipes. Fox alone decides which ID a UUID may select. */
public record NameplateStyle(String id, String role, String label, int shadow, int midtone,
                             int highlight, double defaultResolution, Effect effect) {
    public enum Effect { LIQUID, DESPITE, DEFEATED_CIRCLES, HELIOPOLIS, NOTHINGS_OKAY }

    public static final NameplateStyle MISSING = new NameplateStyle("nothings-okay", "supporter",
            "Nothing's Okay", 0x000000, 0xdc00df, 0xffffff, 1, Effect.NOTHINGS_OKAY);
    public static final List<NameplateStyle> CATALOG = List.of(
            load("supporter-gold", "supporter", "Ralle Gold"),
            new NameplateStyle("despite", "supporter", "Despite", 0x02091a, 0x00dcc8, 0x56ff71, 1, Effect.DESPITE),
            new NameplateStyle("defeated-circles", "supporter", "Defeated Circles",
                    0x111427, 0x636a96, 0xd9e3ff, 1, Effect.DEFEATED_CIRCLES),
            new NameplateStyle("heliopolis", "supporter", "Heliopolis", 0x0d150c, 0x3b582d, 0xb8e09c, 1, Effect.HELIOPOLIS),
            MISSING,
            load("contributor-green", "contributor", "Contributor Green"),
            load("contributor-green-alt", "contributor", "Contributor Green Alt"),
            load("contributor-blue", "contributor", "Contributor Blue"),
            load("admin-white", "admin", "Admin White"),
            load("admin-red", "admin", "Admin Red")
    );

    /** Bundled recipes are visual data; preview identities and supporter flags grant no permissions. */
    private static NameplateStyle load(String id, String role, String label) {
        String path = "/assets/ralle/nameplate_presets/" + id + ".json";
        try (var stream = NameplateStyle.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing nameplate preset: " + id);
            var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(
                    stream, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            if (!"ralle-supporter-look-v1".equals(json.get("schema").getAsString())
                    || !"liquid".equals(json.get("effect").getAsString())
                    || json.get("seed").getAsInt() != LiquidMaterial.SEED
                    || json.get("speed").getAsDouble() != LiquidMaterial.SPEED
                    || json.get("scale").getAsDouble() != LiquidMaterial.SCALE
                    || json.get("warp").getAsDouble() / 100 != LiquidMaterial.WARP
                    || json.get("shine").getAsDouble() / 100 != LiquidMaterial.SHINE)
                throw new IllegalArgumentException("Unsupported liquid recipe");
            double resolution = json.get("resolution").getAsDouble();
            LiquidMaterial.width(resolution);
            return new NameplateStyle(id, role, label, color(json, "dark"), color(json, "gold"),
                    color(json, "light"), resolution, Effect.LIQUID);
        } catch (java.io.IOException | RuntimeException failure) {
            throw new IllegalStateException("Cannot load bundled nameplate preset: " + id, failure);
        }
    }

    private static int color(com.google.gson.JsonObject json, String key) {
        String value = json.get(key).getAsString();
        if (!value.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Invalid preset color");
        return Integer.parseInt(value.substring(1), 16);
    }

    /** The checker repeats horizontally in square cells. All other effects fit the whole surface. */
    public float uMax(float width, float height) {
        return effect == Effect.NOTHINGS_OKAY ? width / height : 1f;
    }

    public static Optional<NameplateStyle> byId(String id) {
        return CATALOG.stream().filter(style -> style.id.equals(id)).findFirst();
    }

    public static List<NameplateStyle> available(Set<String> grants) {
        return CATALOG.stream().filter(style -> allowed(style.id(), grants)).toList();
    }

    /** Fox v1 grants are hierarchical: Contributor includes Supporter; Admin includes both. */
    public static boolean allowed(String styleId, Set<String> grants) {
        var style = byId(styleId);
        if (style.isEmpty() || grants == null) return false;
        return switch (style.get().role()) {
            case "supporter" -> grants.contains("supporter") || grants.contains("contributor") || grants.contains("admin");
            case "contributor" -> grants.contains("contributor") || grants.contains("admin");
            case "admin" -> grants.contains("admin");
            default -> false;
        };
    }
}
