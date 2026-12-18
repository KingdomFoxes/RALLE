package org.kingdomfoxes.ralle.cosmetics;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One Fox lookup result. Only a valid grant and a non-null selection can produce a decoration. */
public record CosmeticIdentity(UUID minecraftUuid, Set<String> grants, String selectedStyleId, long revision) {
    public CosmeticIdentity {
        Objects.requireNonNull(minecraftUuid, "minecraftUuid");
        grants = Set.copyOf(Objects.requireNonNull(grants, "grants"));
        if (!Set.of("supporter", "contributor", "admin").containsAll(grants) || revision < 0)
            throw new IllegalArgumentException("Invalid Fox cosmetic metadata");
        // A newer Fox catalog may contain IDs this client cannot draw. Never treat those IDs as
        // selectable, trust a resource path from the server, or mask an unauthorized known selection.
        if (selectedStyleId != null && (grants.isEmpty() || !selectedStyleId.matches("[a-z0-9][a-z0-9_-]{0,63}")
                || NameplateStyle.byId(selectedStyleId).isPresent() && !NameplateStyle.allowed(selectedStyleId, grants)))
            throw new IllegalArgumentException("Invalid or unauthorized style");
    }

    public boolean missingStyle() {
        return selectedStyleId != null && NameplateStyle.byId(selectedStyleId).isEmpty();
    }

    public NameplateStyle selectedStyle() {
        return selectedStyleId == null ? null : NameplateStyle.byId(selectedStyleId).orElse(NameplateStyle.MISSING);
    }

    /** Settings access follows Fox grants even before the player selects a style. */
    public boolean hasNameplateAccess() {
        return !NameplateStyle.available(grants).isEmpty();
    }

    public static CosmeticIdentity neutral(UUID uuid, long revision) {
        return new CosmeticIdentity(uuid, Set.of(), null, revision);
    }
}
