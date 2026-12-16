package org.kingdomfoxes.ralle.classes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Normalized book evidence, separate from mutable artwork and the latest menu position.
 * This is an observation, not a server UUID. Unknown non-progress details remain identifying.
 */
public record ClassIdentity(String name, List<String> details) {
    private static final HexFormat HEX = HexFormat.of();
    private static final ThreadLocal<MessageDigest> SHA256 = ThreadLocal.withInitial(ClassIdentity::newSha256);

    public ClassIdentity {
        name = ClassCharacter.text(name, 128);
        details = List.copyOf(details);
        if (details.size() > 32) throw new IllegalArgumentException("Too much character evidence");
        for (int i = 0, n = details.size(); i < n; i++) ClassCharacter.text(details.get(i), 512);
    }

    public String fingerprint() {
        // Length framing avoids ambiguous field boundaries; the tag versions normalization.
        int estimated = 32 + name.length() + details.size() * 24;
        var value = new StringBuilder(estimated).append("ralle-class-identity-v2\n")
                .append(name.length()).append(':').append(name).append('\n');
        for (int i = 0, n = details.size(); i < n; i++) {
            String field = details.get(i);
            value.append(field.length()).append(':').append(field).append('\n');
        }
        return sha256Hex(value.toString());
    }

    static String sha256Hex(String value) {
        var digest = SHA256.get();
        digest.reset();
        return HEX.formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private static MessageDigest newSha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public String reference(int slot) { return ClassCharacter.OBSERVATION_PREFIX + slot + ":v2-" + fingerprint(); }

    String reference(int slot, String fingerprint) {
        return ClassCharacter.OBSERVATION_PREFIX + slot + ":v2-" + fingerprint;
    }

    /** Normalize the exact class field and its default title, never arbitrary nickname text.
     * Keep the original evidence/fingerprint intact for older saved reference validation.
     */
    public ClassIdentity forMatching() {
        String type = ClassReskins.type(this);
        String family = ClassReskins.family(type);
        if (family.equals(type)) return this;
        int n = details.size();
        var normalized = new String[n];
        for (int i = 0; i < n; i++) normalized[i] = ClassReskins.classLine(details.get(i));
        return new ClassIdentity(name.equals(type) ? family : name, List.of(normalized));
    }

    public static String fingerprint(String reference) {
        if (reference == null || !reference.startsWith(ClassCharacter.OBSERVATION_PREFIX)) return null;
        int i = ClassCharacter.OBSERVATION_PREFIX.length();
        int len = reference.length();
        int digitsStart = i;
        while (i < len) {
            char c = reference.charAt(i);
            if (c < '0' || c > '9') break;
            i++;
        }
        if (i == digitsStart || i >= len || reference.charAt(i) != ':') return null;
        i++;
        if (reference.startsWith("ambiguous-", i)) i += 10;
        if (!reference.startsWith("v2-", i)) return null;
        i += 3;
        if (len - i != 64) return null;
        for (int j = i; j < len; j++) {
            char c = reference.charAt(j);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return null;
        }
        return reference.substring(i);
    }

    public static boolean ambiguous(String reference) { return reference != null && reference.contains(":ambiguous-v"); }
}
