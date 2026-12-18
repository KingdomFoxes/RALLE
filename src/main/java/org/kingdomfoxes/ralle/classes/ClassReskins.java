package org.kingdomfoxes.ralle.classes;

/** Only Wynncraft's known cosmetic pairs share a family; unrelated classes never do. */
final class ClassReskins {
    private static final String CLASS_FIELD = "- Class: ";
    private ClassReskins() {}

    static String family(String type) {
        return switch (type) {
            case "Archer", "Hunter" -> "Archer";
            case "Mage", "Dark Wizard" -> "Mage";
            case "Warrior", "Knight" -> "Warrior";
            case "Assassin", "Ninja" -> "Assassin";
            case "Shaman", "Skyseer" -> "Shaman";
            default -> type;
        };
    }

    static String classLine(String line) {
        return switch (line) {
            case "- Class: Hunter" -> "- Class: Archer";
            case "- Class: Dark Wizard" -> "- Class: Mage";
            case "- Class: Knight" -> "- Class: Warrior";
            case "- Class: Ninja" -> "- Class: Assassin";
            case "- Class: Skyseer" -> "- Class: Shaman";
            default -> line;
        };
    }

    static String type(ClassIdentity identity) {
        String found = null;
        var details = identity.details();
        for (int i = 0, n = details.size(); i < n; i++) {
            String line = details.get(i);
            if (line.startsWith(CLASS_FIELD)) {
                if (found != null) return "";
                found = line;
            }
        }
        return found == null ? "" : found.substring(CLASS_FIELD.length());
    }
}
