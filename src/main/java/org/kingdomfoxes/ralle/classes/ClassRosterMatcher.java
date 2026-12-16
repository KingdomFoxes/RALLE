package org.kingdomfoxes.ralle.classes;

import java.util.*;

/** One-to-one reconciliation of complete naturally received books. No name/position fallback.
 * Semantic identity gates every match. Progress and artwork are refreshable witnesses, not keys.
 */
final class ClassRosterMatcher {
    private static final Object DUPLICATE = new Object();

    private ClassRosterMatcher() {}

    record MatchOutput(List<ClassCharacter> characters, Map<String, String> evidence) {}

    static List<ClassCharacter> match(List<ClassCharacter> incoming, List<ClassCharacter> saved, boolean complete) {
        return matchInternal(incoming, saved, complete, null, false).characters();
    }

    static MatchOutput matchWithEvidence(
            List<ClassCharacter> incoming,
            List<ClassCharacter> saved,
            boolean complete,
            Map<ClassIdentity, String> knownFingerprints
    ) {
        return matchInternal(incoming, saved, complete, knownFingerprints, true);
    }

    private static MatchOutput matchInternal(
            List<ClassCharacter> incoming,
            List<ClassCharacter> saved,
            boolean complete,
            Map<ClassIdentity, String> knownFingerprints,
            boolean buildEvidence
    ) {
        int incomingSize = incoming.size();
        var liveEntries = new LiveEntry[incomingSize];
        var liveByIdentity = new LinkedHashMap<ClassIdentity, List<LiveEntry>>(Math.max(4, incomingSize * 2));

        for (int i = 0; i < incomingSize; i++) {
            var c = incoming.get(i);
            var matchingIdentity = c.identity().forMatching();
            var matchingProgress = c.book() == null ? null : c.book().matchingProgress();
            var entry = new LiveEntry(i, c, matchingIdentity, matchingProgress);
            liveEntries[i] = entry;
            liveByIdentity.computeIfAbsent(matchingIdentity, ignored -> new ArrayList<>(4)).add(entry);
        }

        Map<ClassIdentity, List<SavedEntry>> oldByIdentity = Map.of();
        Map<ClassIdentity, List<String>> allSavedIdsByIdentity = Map.of();
        if (!saved.isEmpty() && !liveByIdentity.isEmpty()) {
            oldByIdentity = new HashMap<>(Math.max(4, liveByIdentity.size() * 2));
            allSavedIdsByIdentity = new HashMap<>(Math.max(4, liveByIdentity.size() * 2));
            for (int i = 0, n = saved.size(); i < n; i++) {
                var c = saved.get(i);
                if (c.identity() == null) continue;
                var matchingIdentity = c.identity().forMatching();
                if (!liveByIdentity.containsKey(matchingIdentity)) continue;
                allSavedIdsByIdentity.computeIfAbsent(matchingIdentity, ignored -> new ArrayList<>(4)).add(c.id());
                if (!unresolved(c)) {
                    var progress = c.book() == null ? null : c.book().matchingProgress();
                    var list = oldByIdentity.computeIfAbsent(matchingIdentity, ignored -> new ArrayList<>(4));
                    list.add(new SavedEntry(list.size(), c, progress));
                }
            }
        }

        var matchedOld = new ClassCharacter[incomingSize];
        var distinguishableAll = new boolean[incomingSize];
        for (var group : liveByIdentity.entrySet()) {
            var live = group.getValue();
            int liveSize = live.size();
            if (liveSize == 1) {
                var liveEntry = live.get(0);
                distinguishableAll[liveEntry.index] = true;
                var old = oldByIdentity.get(group.getKey());
                if (old == null || old.size() != 1) {
                    if (old != null && !old.isEmpty()) {
                        var used = new boolean[old.size()];
                        var dist = new boolean[] {true};
                        int matchedCount = pairSmall(live, old, matchedOld, used, dist, true);
                        if (matchedCount == 0) pairSmall(live, old, matchedOld, used, dist, false);
                    }
                    continue;
                }
                var oldEntry = old.get(0);
                if (liveEntry.character.book().canFollow(oldEntry.character.book())) {
                    boolean progressMatch = liveEntry.matchingProgress != null
                            && liveEntry.matchingProgress.equals(oldEntry.matchingProgress);
                    boolean spriteMatch = liveEntry.character.sprite() != null
                            && liveEntry.character.sprite().equals(oldEntry.character.sprite());
                    if (progressMatch || spriteMatch || complete) {
                        matchedOld[liveEntry.index] = oldEntry.character;
                    }
                }
                continue;
            }

            boolean[] distinguishable = computeDistinguishable(live, distinguishableAll);
            var old = oldByIdentity.get(group.getKey());
            if (old == null || old.isEmpty()) continue;
            int oldSize = old.size();
            var used = new boolean[oldSize];
            boolean small = liveSize <= 8 && oldSize <= 8;
            // An exact, unique progression snapshot can distinguish two identically styled Mages.
            int matchedCount = small
                    ? pairSmall(live, old, matchedOld, used, distinguishable, true)
                    : pairHashed(live, old, matchedOld, used, distinguishable, true);
            // Artwork can witness continuity without becoming part of the retained reference.
            if (matchedCount < liveSize) {
                matchedCount += small
                        ? pairSmall(live, old, matchedOld, used, distinguishable, false)
                        : pairHashed(live, old, matchedOld, used, distinguishable, false);
            }
            // One changed entry among otherwise exactly matched peers has only one assignment.
            // Never use this elimination after an addition/removal or an incomplete update.
            if (complete && liveSize == oldSize && matchedCount == liveSize - 1) {
                int remainingIdx = -1;
                for (int i = 0; i < liveSize; i++) {
                    if (matchedOld[live.get(i).index] == null) { remainingIdx = i; break; }
                }
                if (remainingIdx >= 0 && distinguishable[remainingIdx]) {
                    var remainingLive = live.get(remainingIdx);
                    SavedEntry remainingOld = null;
                    for (int i = 0; i < oldSize; i++) {
                        if (!used[i]) { remainingOld = old.get(i); break; }
                    }
                    if (remainingOld != null
                            && remainingLive.character.book().canFollow(remainingOld.character.book())) {
                        matchedOld[remainingLive.index] = remainingOld.character;
                    }
                }
            }
        }

        Map<ClassIdentity, String> fingerprints = knownFingerprints;
        Map<ClassIdentity, String> saltCache = null;
        var result = new ClassCharacter[incomingSize];
        var evidence = buildEvidence ? new LinkedHashMap<String, String>(Math.max(4, incomingSize * 2)) : Map.<String, String>of();

        for (int i = 0; i < incomingSize; i++) {
            var entry = liveEntries[i];
            var live = entry.character;
            var old = matchedOld[i];
            String id;
            String witnessText = null;
            if (old != null) {
                id = old.id();
            } else {
                boolean ambiguous = !distinguishableAll[i];
                // Birth evidence only allocates a local reference. Subsequent changes keep it.
                String salt = "";
                if (!ambiguous) {
                    var savedIds = allSavedIdsByIdentity.get(entry.matchingIdentity);
                    if (savedIds != null && !savedIds.isEmpty()) {
                        if (saltCache == null) saltCache = new HashMap<>(4);
                        salt = saltCache.computeIfAbsent(entry.matchingIdentity, ignored -> buildSalt(savedIds));
                    }
                }
                if (fingerprints == null) fingerprints = new HashMap<>(Math.max(4, liveByIdentity.size() * 2));
                witnessText = formatWitness(entry, fingerprints);
                id = ClassCharacter.OBSERVATION_PREFIX + live.book().slot() + ":"
                        + (ambiguous ? "ambiguous-v3-" : "v3-")
                        + ClassIdentity.sha256Hex(witnessText + "\n" + live.book().slot() + salt);
            }
            // A v2 reference embeds the original evidence hash. Retain that semantic baseline
            // while refreshing the separately stored presentation and book observation.
            var matched = new ClassCharacter(id, live.type(), live.nickname(), live.sprite(),
                    old == null ? live.identity() : old.identity(), live.book());
            result[i] = matched;
            if (buildEvidence) {
                if (fingerprints == null) fingerprints = new HashMap<>(Math.max(4, liveByIdentity.size() * 2));
                evidence.put(matched.id(), witnessText != null ? witnessText : formatWitness(entry, fingerprints));
            }
        }
        return new MatchOutput(List.of(result), evidence);
    }

    private static boolean[] computeDistinguishable(List<LiveEntry> live, boolean[] distinguishableAll) {
        int n = live.size();
        var dist = new boolean[n];
        if (n <= 8) {
            Arrays.fill(dist, true);
            for (int i = 0; i < n; i++) {
                var a = live.get(i);
                for (int j = i + 1; j < n; j++) {
                    var b = live.get(j);
                    if (Objects.equals(a.character.sprite(), b.character.sprite())
                            && Objects.equals(a.matchingProgress, b.matchingProgress)) {
                        dist[i] = false;
                        dist[j] = false;
                    }
                }
                distinguishableAll[a.index] = dist[i];
            }
            return dist;
        }
        var counts = new HashMap<WitnessKey, Integer>(n * 2);
        var keys = new WitnessKey[n];
        for (int i = 0; i < n; i++) {
            var e = live.get(i);
            var key = new WitnessKey(e.character.sprite(), e.matchingProgress);
            keys[i] = key;
            counts.merge(key, 1, Integer::sum);
        }
        for (int i = 0; i < n; i++) {
            boolean unique = Integer.valueOf(1).equals(counts.get(keys[i]));
            dist[i] = unique;
            distinguishableAll[live.get(i).index] = unique;
        }
        return dist;
    }

    private static int pairSmall(
            List<LiveEntry> live,
            List<SavedEntry> old,
            ClassCharacter[] matchedOld,
            boolean[] used,
            boolean[] distinguishable,
            boolean byProgress
    ) {
        int liveSize = live.size();
        int oldSize = old.size();
        int newlyMatched = 0;
        for (int i = 0; i < liveSize; i++) {
            var candidate = live.get(i);
            if (matchedOld[candidate.index] != null || !distinguishable[i]) continue;
            Object value = byProgress ? candidate.matchingProgress : candidate.character.sprite();
            if (value == null) continue;
            boolean uniqueLive = true;
            for (int j = 0; j < liveSize; j++) {
                if (j == i) continue;
                var other = live.get(j);
                if (value.equals(byProgress ? other.matchingProgress : other.character.sprite())) {
                    uniqueLive = false;
                    break;
                }
            }
            if (!uniqueLive) continue;
            SavedEntry match = null;
            boolean uniqueOld = true;
            for (int j = 0; j < oldSize; j++) {
                var other = old.get(j);
                if (value.equals(byProgress ? other.matchingProgress : other.character.sprite())) {
                    if (match != null) { uniqueOld = false; break; }
                    match = other;
                }
            }
            if (!uniqueOld || match == null || used[match.index]
                    || !candidate.character.book().canFollow(match.character.book())) continue;
            matchedOld[candidate.index] = match.character;
            used[match.index] = true;
            newlyMatched++;
        }
        return newlyMatched;
    }

    private static int pairHashed(
            List<LiveEntry> live,
            List<SavedEntry> old,
            ClassCharacter[] matchedOld,
            boolean[] used,
            boolean[] distinguishable,
            boolean byProgress
    ) {
        int liveSize = live.size();
        int oldSize = old.size();
        var liveCounts = new HashMap<Object, Integer>(Math.max(4, liveSize * 2));
        for (int i = 0; i < liveSize; i++) {
            var entry = live.get(i);
            Object key = byProgress ? entry.matchingProgress : entry.character.sprite();
            if (key != null) liveCounts.merge(key, 1, Integer::sum);
        }
        var oldUnique = new HashMap<Object, Object>(Math.max(4, oldSize * 2));
        for (int i = 0; i < oldSize; i++) {
            var entry = old.get(i);
            Object key = byProgress ? entry.matchingProgress : entry.character.sprite();
            if (key != null) oldUnique.merge(key, entry, (existing, incoming) -> DUPLICATE);
        }
        int newlyMatched = 0;
        for (int i = 0; i < liveSize; i++) {
            var candidate = live.get(i);
            if (matchedOld[candidate.index] != null || !distinguishable[i]) continue;
            Object value = byProgress ? candidate.matchingProgress : candidate.character.sprite();
            if (value == null || !Integer.valueOf(1).equals(liveCounts.get(value))) continue;
            Object matchObj = oldUnique.get(value);
            if (!(matchObj instanceof SavedEntry match) || used[match.index]
                    || !candidate.character.book().canFollow(match.character.book())) continue;
            matchedOld[candidate.index] = match.character;
            used[match.index] = true;
            newlyMatched++;
        }
        return newlyMatched;
    }

    private static String buildSalt(List<String> savedIds) {
        var sorted = new ArrayList<String>(savedIds);
        Collections.sort(sorted);
        var sb = new StringBuilder(sorted.size() * 80);
        for (int i = 0, n = sorted.size(); i < n; i++) sb.append('\n').append(sorted.get(i));
        return sb.toString();
    }

    private static String formatWitness(LiveEntry entry, Map<ClassIdentity, String> fingerprints) {
        String identityFingerprint = fingerprints.computeIfAbsent(entry.matchingIdentity, ClassIdentity::fingerprint);
        return formatWitness(identityFingerprint, entry.character.sprite(), entry.matchingProgress);
    }

    static boolean unresolved(ClassCharacter character) { return character.id().contains(":ambiguous-v3-"); }

    static String witness(ClassCharacter character) {
        return formatWitness(character.identity().forMatching().fingerprint(),
                character.sprite(), character.book().matchingProgress());
    }

    private static String formatWitness(String identityFingerprint, ClassSprite sprite, List<String> progress) {
        int estimated = identityFingerprint.length() + 32 + progress.size() * 24;
        var value = new StringBuilder(estimated).append(identityFingerprint).append('\n')
                .append(sprite.model()).append('\n').append(sprite.tint()).append('\n');
        for (int i = 0, n = progress.size(); i < n; i++) {
            String line = progress.get(i);
            value.append(line.length()).append(':').append(line).append('\n');
        }
        return value.toString();
    }

    private record WitnessKey(ClassSprite sprite, List<String> progress) {}
    private record LiveEntry(int index, ClassCharacter character, ClassIdentity matchingIdentity,
                             List<String> matchingProgress) {}
    private record SavedEntry(int index, ClassCharacter character, List<String> matchingProgress) {}
}
