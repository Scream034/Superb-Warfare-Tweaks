package com.paralax.sbwtweaks.artillery.pattern;

import com.atsuishio.superbwarfare.entity.projectile.MortarShellEntity;
import com.paralax.sbwtweaks.SbwTweaks;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Enumerates the available artillery shell types.
 *
 * <p>Each value maps directly to a {@link MortarShellEntity.Type} used by
 * SuperBWarfare when spawning the projectile entity.
 *
 * @author paralax
 * @since 1.1.0
 */
public enum ShellType {

    /** Standard high-explosive mortar shell. Full damage and explosion. */
    HE("HE", MortarShellEntity.Type.NORMAL),

    /** Smoke mortar shell. Creates a smoke screen on impact via {@code SmokeDecoyEntity}. */
    SMOKE("Smoke", MortarShellEntity.Type.SMOKE),

    /** White phosphorus shell. Incendiary area denial on impact. */
    WP("WP", MortarShellEntity.Type.WP);

    /** Human-readable display name for tooltips and debug output. */
    public final String displayName;

    /** The corresponding SBW entity type set via {@link MortarShellEntity#setType}. */
    private final MortarShellEntity.Type entityType;

    ShellType(@Nonnull String displayName, @Nonnull MortarShellEntity.Type entityType) {
        this.displayName = displayName;
        this.entityType = entityType;
    }

    /**
     * Returns the SBW entity type for this shell.
     *
     * @return the corresponding {@link MortarShellEntity.Type}
     */
    @Nonnull
    public MortarShellEntity.Type toEntityType() {
        return entityType;
    }

    /**
     * Parses a string into a {@link ShellType}, falling back to {@link #HE} on failure.
     *
     * @param name the string to parse (case-insensitive)
     * @return the matching shell type, or {@code HE} if unrecognized
     */
    @Nonnull
    public static ShellType parse(@Nullable String name) {
        if (name == null || name.isEmpty()) return HE;
        // Allow both "HE" and "MORTAR_HE" formats for convenience
        String upper = name.toUpperCase().replace("MORTAR_", "");
        try {
            return valueOf(upper);
        } catch (IllegalArgumentException e) {
            SbwTweaks.LOGGER.warn("[SBW Tweaks] Unknown shell_type '{}', defaulting to HE.", name);
            return HE;
        }
    }
}