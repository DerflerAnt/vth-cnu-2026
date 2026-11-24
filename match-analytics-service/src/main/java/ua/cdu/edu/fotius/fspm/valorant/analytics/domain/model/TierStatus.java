package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

/**
 * Зміна рангу після матчу. Значення віддає rank-calculator-service як рядок;
 * тут ми перетворюємо їх у типобезпечний enum (захист від опечаток).
 */
public enum TierStatus {
    PROMOTED,
    MAINTAINED,
    DEMOTED;

    public static TierStatus from(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException("INVALID_TIER_STATUS", "TierStatus cannot be null or blank");
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new DomainException("INVALID_TIER_STATUS", "Unknown tier status: " + raw);
        }
    }
}
