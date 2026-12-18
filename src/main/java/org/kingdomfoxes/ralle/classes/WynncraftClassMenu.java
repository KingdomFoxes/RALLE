package org.kingdomfoxes.ralle.classes;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/** Decoder for the character book observed in the 2026-10-19 game captures.
 * The book has no character UUIDs. References require an exact normalized live evidence match;
 * identical entries in different positions are deliberately not distinguishable.
 */
public final class WynncraftClassMenu {
    public static final int MENU_SIZE = 54;
    public static final String TITLE = new String(Character.toChars(0xCFFD5)) + "\uE01F";
    // Verified selector blocks in the original, 2.2.6 and December 2026 potion tables.
    private static final int[] BOOK_MODEL_OFFSETS = {0, 10, 13};
    private static final int[] CHARACTER_SLOTS = {
            9, 10, 11, 18, 19, 20, 27, 28, 29, 36, 37, 38, 45, 46, 47};
    private static final String[] PROGRESS_FIELDS = {"- Time Played: ", "- Location: ", "- Level: "};
    private static final Set<String> TYPES = Set.of("Archer", "Hunter", "Mage", "Dark Wizard",
            "Warrior", "Knight", "Assassin", "Ninja", "Shaman", "Skyseer");

    public record Result(List<ClassCharacter> characters, Map<String, Integer> slots,
                         Map<String, String> evidence, boolean complete, Map<String, String> legacyReferences,
                         boolean autoOpenEnabled, Set<String> provisional) {
        public Result { characters = List.copyOf(characters); slots = Map.copyOf(slots); evidence = Map.copyOf(evidence); legacyReferences = Map.copyOf(legacyReferences); provisional = Set.copyOf(provisional); }
        public List<ClassCharacter> discoveredCharacters() { return characters.stream().filter(c -> !provisional.contains(c.id())).toList(); }
        public ClassScan scan(UUID account) { return new ClassScan(account, discoveredCharacters(), complete); }
        public String canonicalReference(String reference) {
            return slots.containsKey(reference) ? reference : legacyReferences.getOrDefault(reference, reference);
        }
        /** No fallback by position, nickname or type. Normalized identifying evidence must match,
         * and its position-independent evidence must occur exactly once in this complete live book. */
        public OptionalInt resolve(String reference) {
            reference = canonicalReference(reference);
            String fingerprint = evidence.get(reference);
            Integer slot = slots.get(reference);
            if (!complete || slot == null || fingerprint == null) return OptionalInt.empty();
            int matches = 0;
            for (String value : evidence.values()) {
                if (fingerprint.equals(value) && ++matches > 1) return OptionalInt.empty();
            }
            return matches == 1 ? OptionalInt.of(slot) : OptionalInt.empty();
        }

        public String matchStatus(String reference) {
            if (!complete) return "partial-book";
            String canonical = canonicalReference(reference);
            if (!slots.containsKey(canonical)) return "reference-not-matched";
            return resolve(reference).isPresent() ? "matched" : "identical-observations";
        }
    }

    private WynncraftClassMenu() {}
    public static boolean matchesTitle(String title) { return TITLE.equals(title); }
    public static int characterNumber(String reference) {
        if (reference == null || !reference.startsWith(ClassCharacter.OBSERVATION_PREFIX)) return -1;
        int start = ClassCharacter.OBSERVATION_PREFIX.length();
        int colon = reference.indexOf(':', start);
        if (colon <= start) return -1;
        int slot = 0;
        for (int i = start; i < colon; i++) {
            char c = reference.charAt(i);
            if (c < '0' || c > '9') return -1;
            slot = slot * 10 + (c - '0');
            if (slot >= MENU_SIZE) return -1;
        }
        int number = slotIndex(slot);
        return number < 0 ? -1 : number + 1;
    }

    public static int bookSlot(ClassCharacter character) {
        if (character.book() != null) return character.book().slot();
        int number = characterNumber(character.id());
        return number < 0 ? -1 : CHARACTER_SLOTS[number - 1];
    }

    public static int characterNumber(ClassCharacter character) { return slotIndex(bookSlot(character)) + 1; }

    private static int slotIndex(int slot) {
        for (int i = 0; i < CHARACTER_SLOTS.length; i++) if (CHARACTER_SLOTS[i] == slot) return i;
        return -1;
    }

    /** Reads only controls, allowing the prerequisite to be checked before character discovery is enabled. */
    public static Optional<Boolean> autoOpenState(String title, List<ItemStack> items) {
        return controls(title, items).map(BookControls::autoOpenEnabled);
    }

    private record BookControls(int modelOffset, boolean autoOpenEnabled) {}

    private static Optional<BookControls> controls(String title, List<ItemStack> items) {
        if (!matchesTitle(title) || items.size() != MENU_SIZE) return Optional.empty();
        for (int offset : BOOK_MODEL_OFFSETS) {
            if (!marker(items.get(7), "Cancel Deletion", 559 + offset)
                    || !marker(items.get(25), "Character Backups", 561 + offset)) continue;
            var autoOpen = items.get(53);
            if (marker(autoOpen, "Auto Open", 599 + offset)) return Optional.of(new BookControls(offset, true));
            if (marker(autoOpen, "Auto Open", 598 + offset)) return Optional.of(new BookControls(offset, false));
        }
        return Optional.empty();
    }

    /** Exact title plus independent control signatures keep housing/inventory/editor menus out. */
    public static Optional<Result> decode(String title, List<ItemStack> items) {
        return decode(title, items, List.of());
    }

    /** Saved artwork may prove an old hash even when the live icon has since changed. */
    public static Optional<Result> decode(String title, List<ItemStack> items, List<ClassCharacter> saved) {
        var controls = controls(title, items);
        if (controls.isEmpty()) return Optional.empty();
        var book = controls.get();
        var characters = new ArrayList<ClassCharacter>(CHARACTER_SLOTS.length);
        var legacyReferences = new LinkedHashMap<String, String>(CHARACTER_SLOTS.length * 4);
        boolean complete = true;

        for (int slot : CHARACTER_SLOTS) {
            var item = items.get(slot);
            if (marker(item, "Create a Character", 562 + book.modelOffset())
                    || marker(item, "Locked Character Slot", 585 + book.modelOffset())) continue;
            var decoded = decodeSlot(slot, item);
            if (decoded == null) { complete = false; continue; }
            var character = decoded.character;
            characters.add(character);

            String slotPrefix = ClassCharacter.OBSERVATION_PREFIX + slot + ":";
            legacyReferences.put(slotPrefix + ClassIdentity.sha256Hex(
                    slot + "\n" + decoded.model + "\n" + decoded.name + "\n" + decoded.joinedRawLines), character.id());
            legacyReferences.put(slotPrefix + ClassIdentity.sha256Hex(
                    slot + "\n" + decoded.model + "\n" + decoded.tint + "\n" + decoded.name + "\n" + decoded.joinedNormalizedLines), character.id());
            // Only the old hash itself proves continuity: matching slot/name/type is insufficient.
            for (int i = 0, n = saved.size(); i < n; i++) {
                var old = saved.get(i);
                if (old.sprite() == null || !isLegacyV1SlotReference(old.id(), slotPrefix)) continue;
                String oldHash = slotPrefix + ClassIdentity.sha256Hex(
                        slot + "\n" + old.sprite().model() + "\n" + old.sprite().tint() + "\n" + decoded.name + "\n" + decoded.joinedNormalizedLines);
                if (old.id().equals(oldHash)) legacyReferences.put(old.id(), character.id());
            }
        }

        var matchOutput = ClassRosterMatcher.matchWithEvidence(characters, saved, complete, null);
        var matched = matchOutput.characters();
        var references = new HashMap<String, String>(Math.max(4, matched.size() * 2));
        var slots = new LinkedHashMap<String, Integer>(Math.max(4, matched.size() * 2));
        for (int i = 0, n = matched.size(); i < n; i++) {
            var character = matched.get(i);
            references.put(characters.get(i).id(), character.id());
            slots.put(character.id(), character.book().slot());
        }
        legacyReferences.replaceAll((old, target) -> references.get(target));
        Set<String> provisional = Set.of();
        if (!complete && !saved.isEmpty() && !matched.isEmpty()) {
            var savedIds = new HashSet<String>(saved.size() * 2);
            var savedIdentities = new HashSet<ClassIdentity>(saved.size() * 2);
            for (int i = 0, n = saved.size(); i < n; i++) {
                var c = saved.get(i);
                savedIds.add(c.id());
                if (c.identity() != null) savedIdentities.add(c.identity().forMatching());
            }
            var provisionalSet = new HashSet<String>();
            for (int i = 0, n = matched.size(); i < n; i++) {
                var character = matched.get(i);
                if (!savedIds.contains(character.id())
                        && savedIdentities.contains(character.identity().forMatching())) {
                    provisionalSet.add(character.id());
                }
            }
            provisional = provisionalSet;
        }
        return Optional.of(new Result(matched, slots, matchOutput.evidence(), complete, legacyReferences,
                book.autoOpenEnabled(), provisional));
    }

    private record DecodedSlot(
            ClassCharacter character,
            String name,
            float model,
            int tint,
            String joinedRawLines,
            String joinedNormalizedLines
    ) {}

    private static DecodedSlot decodeSlot(int slot, ItemStack item) {
        if (item == null || !item.is(Items.POTION)) return null;
        var lore = item.get(DataComponents.LORE);
        if (lore == null) return null;
        var loreLines = lore.lines();
        int lineCount = loreLines.size();
        if (lineCount > 32) return null;

        var cleaned = new String[lineCount];
        boolean hasSelect = false;
        boolean hasEdit = false;
        String type = null;
        int classCount = 0;
        int timePlayedCount = 0;
        int locationCount = 0;
        int levelCount = 0;
        int nonBlankCount = 0;

        for (int i = 0; i < lineCount; i++) {
            String line = clean(loreLines.get(i).getString());
            if (line.length() > 512) return null;
            cleaned[i] = line;
            if (!line.isBlank()) nonBlankCount++;
            if (line.equals("Left-Click to Select")) hasSelect = true;
            else if (line.equals("Right-Click to Edit")) hasEdit = true;
            else if (line.startsWith("- Class: ")) {
                type = line.substring(9);
                classCount++;
            } else if (line.startsWith(PROGRESS_FIELDS[0]) && line.length() > PROGRESS_FIELDS[0].length()) {
                timePlayedCount++;
            } else if (line.startsWith(PROGRESS_FIELDS[1]) && line.length() > PROGRESS_FIELDS[1].length()) {
                locationCount++;
            } else if (line.startsWith(PROGRESS_FIELDS[2]) && line.length() > PROGRESS_FIELDS[2].length()) {
                levelCount++;
            }
        }
        // Required observed fields also prevent incomplete per-slot updates from creating entries.
        if (!hasSelect || !hasEdit || classCount != 1 || !TYPES.contains(type)
                || timePlayedCount != 1 || locationCount != 1 || levelCount != 1) {
            return null;
        }

        String name = name(item);
        if (name.isBlank() || name.length() > 128) return null;
        var modelData = item.get(DataComponents.CUSTOM_MODEL_DATA);
        if (modelData == null || modelData.floats().size() != 1) return null;
        float model = modelData.floats().getFirst();
        if (!Float.isFinite(model)) return null;

        var normalized = cleaned.clone();
        for (int i = 0; i < lineCount; i++) {
            String line = normalized[i];
            for (String field : PROGRESS_FIELDS) {
                if (line.startsWith(field)) {
                    normalized[i] = field + "<progress>";
                    break;
                }
            }
            if (line.equals("Content Progress") && i + 2 < lineCount
                    && matchesProgressBar(normalized[i + 1]) && matchesContentCount(normalized[i + 2])) {
                normalized[i + 1] = "<content progress>";
                normalized[i + 2] = "<content count>";
            }
        }

        var nonBlankProgress = new String[nonBlankCount];
        var nonBlankDetails = new ArrayList<String>(nonBlankCount);
        int pIdx = 0;
        for (int i = 0; i < lineCount; i++) {
            if (!cleaned[i].isBlank()) nonBlankProgress[pIdx++] = cleaned[i];
            if (!normalized[i].isBlank()) nonBlankDetails.add(normalized[i]);
        }

        var identity = new ClassIdentity(name, List.copyOf(nonBlankDetails));
        String tempReference = "slot:" + slot;
        var potion = item.get(DataComponents.POTION_CONTENTS);
        int tint = potion == null ? 0xFFFFFF : potion.customColor().orElse(0xFFFFFF);
        var character = new ClassCharacter(tempReference, type, name.equals(type) ? "" : name,
                new ClassSprite(model, tint), identity,
                new ClassBookObservation(slot, List.of(nonBlankProgress)));
        return new DecodedSlot(character, name, model, tint,
                joinLines(cleaned), joinLines(normalized));
    }

    private static boolean isLegacyV1SlotReference(String reference, String slotPrefix) {
        if (!reference.startsWith(slotPrefix)) return false;
        int start = slotPrefix.length();
        if (reference.length() - start != 64) return false;
        for (int i = start; i < reference.length(); i++) {
            char c = reference.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    private static String joinLines(String[] lines) {
        if (lines.length == 0) return "";
        int length = lines.length - 1;
        for (String line : lines) length += line.length();
        var sb = new StringBuilder(length);
        sb.append(lines[0]);
        for (int i = 1; i < lines.length; i++) sb.append('\n').append(lines[i]);
        return sb.toString();
    }

    private static boolean matchesProgressBar(String line) {
        int len = line.length();
        if (len < 3 || line.charAt(0) != '[' || line.charAt(len - 1) != ']') return false;
        for (int i = 1; i < len - 1; i++) {
            char c = line.charAt(i);
            if (!(c == '|' || (c >= '0' && c <= '9') || c == '.' || c == '%' || c == ' ')) return false;
        }
        return true;
    }

    private static boolean matchesContentCount(String line) {
        int len = line.length();
        int i = 0;
        while (i < len && line.charAt(i) >= '0' && line.charAt(i) <= '9') i++;
        if (i == 0 || !line.startsWith(" of ", i)) return false;
        i += 4;
        int secondStart = i;
        while (i < len && line.charAt(i) >= '0' && line.charAt(i) <= '9') i++;
        return i > secondStart && i == len;
    }

    private static boolean marker(ItemStack item, String title, float modelNumber) {
        if (item == null || !item.is(Items.POTION) || !name(item).equals(title)) return false;
        var model = item.get(DataComponents.CUSTOM_MODEL_DATA);
        return model != null && model.floats().size() == 1 && model.floats().getFirst() == modelNumber;
    }

    private static String name(ItemStack item) {
        var name = item.get(DataComponents.CUSTOM_NAME);
        return name == null ? "" : clean(name.getString());
    }

    private static String clean(String text) {
        int len = text.length();
        boolean needsFilter = false;
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                needsFilter = true;
                break;
            }
        }
        if (!needsFilter) return text.strip();

        var result = new StringBuilder(len);
        int i = 0;
        while (i < len) {
            char c = text.charAt(i);
            if (c == '§' && i + 1 < len && !isRegexLineTerminator(text.charAt(i + 1))) {
                i += 2;
                continue;
            }
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            int type = Character.getType(cp);
            if (type != Character.PRIVATE_USE
                    && type != Character.UNASSIGNED
                    && type != Character.SURROGATE
                    && type != Character.FORMAT
                    && !Character.isISOControl(cp)) {
                result.appendCodePoint(cp);
            }
        }
        return result.toString().strip();
    }

    private static boolean isRegexLineTerminator(char c) {
        return c == '\n' || c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029';
    }
}
