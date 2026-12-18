package org.kingdomfoxes.ralle.classes;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class ClassRosterMatcherTest {
    @Test void matchesReferenceBitForBitAcrossComplexAndMaxSizeRosters() {
        for (int size : new int[] {1, 6, 15, 64}) {
            var saved = buildRoster(size, 0, false);
            var incoming = buildMutatedRoster(saved, size);
            for (boolean complete : new boolean[] {true, false}) {
                var expected = referenceMatch(incoming, saved, complete);
                var actual = ClassRosterMatcher.match(incoming, saved, complete);
                assertEquals(expected, actual, "Mismatch for size=" + size + " complete=" + complete);

                var withEvidence = ClassRosterMatcher.matchWithEvidence(incoming, saved, complete, null);
                assertEquals(expected, withEvidence.characters());
                for (var character : expected) {
                    assertEquals(ClassRosterMatcher.witness(character), withEvidence.evidence().get(character.id()));
                }
            }
        }
    }

    @Test void canFollowMatchesExactDecimalHoursAndSuffixedLevels() {
        var base = new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 12.5 hours", "- Level: 105 (Combat)"));
        assertTrue(new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 12.5000 hours", "- Level: 105")).canFollow(base));
        assertTrue(new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 12.5001 hours", "- Level: 106 (Max)")).canFollow(base));
        assertFalse(new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 12.4999 hours", "- Level: 106")).canFollow(base));
        assertFalse(new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 13 hours", "- Level: 104")).canFollow(base));
        assertTrue(new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 1 hour", "- Level: 10")).canFollow(
                new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 0.9999 hours", "- Level: 10"))));
        assertFalse(new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 0.9999 hours", "- Level: 10")).canFollow(
                new ClassBookObservation(9, List.of("- Class: Mage", "- Time Played: 1 hour", "- Level: 10"))));
    }

    @Test void fingerprintParserMatchesLegacyRegexExactly() {
        String hex = "0123456789abcdef".repeat(4);
        assertEquals(hex, ClassIdentity.fingerprint("observed:10:v2-" + hex));
        assertEquals(hex, ClassIdentity.fingerprint("observed:10:ambiguous-v2-" + hex));
        assertNull(ClassIdentity.fingerprint(null));
        assertNull(ClassIdentity.fingerprint("observed:10:v3-" + hex));
        assertNull(ClassIdentity.fingerprint("observed:10:" + hex));
        assertNull(ClassIdentity.fingerprint("observed:10:v2-" + hex.toUpperCase(Locale.ROOT)));
        assertNull(ClassIdentity.fingerprint("observed:10:v2-" + hex.substring(1)));
        assertNull(ClassIdentity.fingerprint("observed::v2-" + hex));
        assertNull(ClassIdentity.fingerprint("observed:10:ambiguous-v3-" + hex));
    }

    private static List<ClassCharacter> buildRoster(int count, int hourOffset, boolean shiftSprites) {
        String[] types = {"Mage", "Dark Wizard", "Archer", "Hunter", "Warrior"};
        var result = new ArrayList<ClassCharacter>(count);
        for (int i = 0; i < count; i++) {
            String type = types[i % types.length];
            int slot = i % 54;
            var details = List.of(
                    "- Class: " + type,
                    "- Time Played: <progress>",
                    "- Location: <progress>",
                    "- Level: <progress>",
                    "Left-Click to Select",
                    "Right-Click to Edit"
            );
            var identity = new ClassIdentity(type, details);
            var progress = List.of(
                    "- Class: " + type,
                    "- Time Played: " + (10 + i + hourOffset) + "." + ((i * 37) % 100) + " hours",
                    "- Location: Detlas",
                    "- Level: " + (50 + (i % 56))
            );
            float model = 575f + (i % 10) + (shiftSprites ? 10f : 0f);
            int tint = 0x101010 + i * 17;
            String id = ClassCharacter.OBSERVATION_PREFIX + slot + ":v3-"
                    + ClassIdentity.sha256Hex("seed-" + i + "-" + slot);
            result.add(new ClassCharacter(id, type, "", new ClassSprite(model, tint),
                    identity, new ClassBookObservation(slot, progress)));
        }
        return result;
    }

    private static List<ClassCharacter> buildMutatedRoster(List<ClassCharacter> saved, int count) {
        var result = new ArrayList<ClassCharacter>(count);
        for (int i = 0; i < count; i++) {
            var old = saved.get(i);
            int slot = (i + 3) % 54;
            // Mix exact matches, artwork refreshes, reskin flips, progression updates, and a duplicate pair.
            if (count >= 6 && i == count - 1) {
                var dup = result.get(0);
                result.add(new ClassCharacter("slot:" + i, dup.type(), dup.nickname(), dup.sprite(),
                        dup.identity(), new ClassBookObservation(slot, dup.book().progress())));
                continue;
            }
            String type = (i % 4 == 0 && old.type().equals("Mage")) ? "Dark Wizard" : old.type();
            var details = List.of(
                    "- Class: " + type,
                    "- Time Played: <progress>",
                    "- Location: <progress>",
                    "- Level: <progress>",
                    "Left-Click to Select",
                    "Right-Click to Edit"
            );
            var identity = new ClassIdentity(type, details);
            List<String> progress = i % 3 == 0
                    ? List.of(
                            "- Class: " + type,
                            "- Time Played: " + (200 + i) + ".25 hours",
                            "- Location: Cinfras",
                            "- Level: " + (106))
                    : old.book().progress();
            ClassSprite sprite = i % 5 == 0
                    ? new ClassSprite(old.sprite().model() + 13f, old.sprite().tint())
                    : old.sprite();
            result.add(new ClassCharacter("slot:" + i, type, "", sprite,
                    identity, new ClassBookObservation(slot, progress)));
        }
        return result;
    }

    /** Exact pre-optimization ClassRosterMatcher kept here as the oracle. */
    private static List<ClassCharacter> referenceMatch(
            List<ClassCharacter> incoming, List<ClassCharacter> saved, boolean complete
    ) {
        var assigned = new HashMap<String, ClassCharacter>();
        for (var identity : incoming.stream().map(c -> c.identity().forMatching()).distinct().toList()) {
            var live = incoming.stream().filter(c -> identity.equals(c.identity().forMatching())).toList();
            var old = saved.stream().filter(c -> c.identity() != null && identity.equals(c.identity().forMatching())
                    && !ClassRosterMatcher.unresolved(c)).toList();
            var used = new HashSet<String>();
            referencePair(live, old, assigned, used, c -> c.book() == null ? null : c.book().matchingProgress());
            referencePair(live, old, assigned, used, ClassCharacter::sprite);
            var remainingLive = live.stream().filter(c -> !assigned.containsKey(c.id())).toList();
            var remainingOld = old.stream().filter(c -> !used.contains(c.id())).toList();
            if (complete && live.size() == old.size() && remainingLive.size() == 1 && remainingOld.size() == 1
                    && referenceDistinguishable(remainingLive.getFirst(), live)
                    && remainingLive.getFirst().book().canFollow(remainingOld.getFirst().book())) {
                assigned.put(remainingLive.getFirst().id(), remainingOld.getFirst());
            }
        }
        var result = new ArrayList<ClassCharacter>();
        for (var live : incoming) {
            var old = assigned.get(live.id());
            String id;
            if (old != null) id = old.id();
            else {
                boolean ambiguous = !referenceDistinguishable(live, incoming);
                String salt = ambiguous ? "" : saved.stream()
                        .filter(c -> c.identity() != null && live.identity().forMatching().equals(c.identity().forMatching()))
                        .map(ClassCharacter::id).sorted().reduce("", (a, b) -> a + "\n" + b);
                id = ClassCharacter.OBSERVATION_PREFIX + live.book().slot() + ":"
                        + (ambiguous ? "ambiguous-v3-" : "v3-")
                        + referenceDigest(referenceWitness(live) + "\n" + live.book().slot() + salt);
            }
            result.add(new ClassCharacter(id, live.type(), live.nickname(), live.sprite(),
                    old == null ? live.identity() : old.identity(), live.book()));
        }
        return List.copyOf(result);
    }

    private static void referencePair(
            List<ClassCharacter> live, List<ClassCharacter> old,
            Map<String, ClassCharacter> assigned, Set<String> used,
            Function<ClassCharacter, Object> witness
    ) {
        for (var candidate : live) {
            if (assigned.containsKey(candidate.id()) || !referenceDistinguishable(candidate, live)) continue;
            var value = witness.apply(candidate);
            if (value == null || live.stream().filter(c -> value.equals(witness.apply(c))).count() != 1) continue;
            var matches = old.stream().filter(c -> value.equals(witness.apply(c))).toList();
            if (matches.size() != 1 || used.contains(matches.getFirst().id())
                    || !candidate.book().canFollow(matches.getFirst().book())) continue;
            assigned.put(candidate.id(), matches.getFirst());
            used.add(matches.getFirst().id());
        }
    }

    private static String referenceWitness(ClassCharacter character) {
        var value = new StringBuilder(character.identity().forMatching().fingerprint()).append('\n')
                .append(character.sprite().model()).append('\n').append(character.sprite().tint()).append('\n');
        for (String line : character.book().matchingProgress()) value.append(line.length()).append(':').append(line).append('\n');
        return value.toString();
    }

    private static boolean referenceDistinguishable(ClassCharacter character, List<ClassCharacter> roster) {
        String evidence = referenceWitness(character);
        return roster.stream().filter(c -> evidence.equals(referenceWitness(c))).count() == 1;
    }

    private static String referenceDigest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
