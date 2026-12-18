package org.kingdomfoxes.ralle.classes;

import java.util.List;

/** Latest received position and progression. Mutable continuity evidence, never a server identity. */
public record ClassBookObservation(int slot, List<String> progress) {
    private static final String HOURS_PREFIX = "- Time Played: ";
    private static final String LEVEL_PREFIX = "- Level: ";

    public ClassBookObservation {
        if (slot < 0 || slot >= 54) throw new IllegalArgumentException("Invalid character slot");
        progress = List.copyOf(progress);
        if (progress.size() > 32) throw new IllegalArgumentException("Too much character progress");
        for (int i = 0, n = progress.size(); i < n; i++) ClassCharacter.text(progress.get(i), 512);
    }

    /** A class reskin changes the class line, but not the progression it witnesses. */
    public List<String> matchingProgress() {
        int n = progress.size();
        for (int i = 0; i < n; i++) {
            String line = progress.get(i);
            String mapped = ClassReskins.classLine(line);
            if (!mapped.equals(line)) {
                var normalized = new String[n];
                for (int j = 0; j < i; j++) normalized[j] = progress.get(j);
                normalized[i] = mapped;
                for (int j = i + 1; j < n; j++) normalized[j] = ClassReskins.classLine(progress.get(j));
                return List.of(normalized);
            }
        }
        return progress;
    }

    /** A new low-level character reusing an old icon must not steal the old shortcut. */
    public boolean canFollow(ClassBookObservation previous) {
        if (previous == null) return true;
        long oldHours = parseHoursScaled(previous.progress);
        if (oldHours >= 0) {
            long nextHours = parseHoursScaled(progress);
            if (nextHours >= 0 && nextHours < oldHours) return false;
        }
        int oldLevel = parseLevel(previous.progress);
        if (oldLevel >= 0) {
            int nextLevel = parseLevel(progress);
            if (nextLevel >= 0 && nextLevel < oldLevel) return false;
        }
        return true;
    }

    /** Matches {@code - Time Played: ([0-9]{1,9}(?:\.[0-9]{1,4})?) hours?} scaled by 10,000, or -1. */
    private static long parseHoursScaled(List<String> lines) {
        for (int i = 0, n = lines.size(); i < n; i++) {
            String line = lines.get(i);
            if (!line.startsWith(HOURS_PREFIX)) continue;
            int end;
            if (line.endsWith(" hours")) end = line.length() - 6;
            else if (line.endsWith(" hour")) end = line.length() - 5;
            else continue;
            int pos = HOURS_PREFIX.length();
            if (pos >= end) continue;
            long whole = 0;
            int wholeDigits = 0;
            while (pos < end) {
                char c = line.charAt(pos);
                if (c < '0' || c > '9') break;
                whole = whole * 10 + (c - '0');
                wholeDigits++;
                pos++;
            }
            if (wholeDigits < 1 || wholeDigits > 9) continue;
            if (pos == end) return whole * 10_000L;
            if (line.charAt(pos) != '.') continue;
            pos++;
            int fracDigits = end - pos;
            if (fracDigits < 1 || fracDigits > 4) continue;
            long frac = 0;
            boolean valid = true;
            for (int j = pos; j < end; j++) {
                char c = line.charAt(j);
                if (c < '0' || c > '9') { valid = false; break; }
                frac = frac * 10 + (c - '0');
            }
            if (!valid) continue;
            for (int pad = fracDigits; pad < 4; pad++) frac *= 10;
            return whole * 10_000L + frac;
        }
        return -1L;
    }

    /** Matches {@code - Level: ([0-9]{1,9})(?: .*)?}, or -1. */
    private static int parseLevel(List<String> lines) {
        for (int i = 0, n = lines.size(); i < n; i++) {
            String line = lines.get(i);
            if (!line.startsWith(LEVEL_PREFIX)) continue;
            int pos = LEVEL_PREFIX.length();
            int len = line.length();
            int level = 0;
            int digits = 0;
            while (pos < len) {
                char c = line.charAt(pos);
                if (c < '0' || c > '9') break;
                level = level * 10 + (c - '0');
                digits++;
                pos++;
            }
            if (digits < 1 || digits > 9) continue;
            if (pos == len || line.charAt(pos) == ' ') return level;
        }
        return -1;
    }
}
