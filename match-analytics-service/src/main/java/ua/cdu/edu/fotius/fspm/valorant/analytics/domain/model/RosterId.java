package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

/**
 * Ідентифікатор ростера з контексту roster-service.
 * Тут це лише посилання за ID (не об'єкт Roster) — межі контекстів не змішуються.
 */
public record RosterId(String value) {
    public RosterId {
        if (value == null || value.isBlank()) {
            throw new DomainException("INVALID_ROSTER_ID", "RosterId cannot be null or blank");
        }
        value = value.trim();
    }
}
