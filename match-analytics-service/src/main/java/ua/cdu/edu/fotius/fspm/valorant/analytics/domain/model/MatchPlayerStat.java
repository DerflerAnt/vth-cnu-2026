package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import java.util.Objects;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

/**
 * Статистика одного гравця в матчі. Це частина агрегату Match (відповідає рядку таблиці match_players).
 * Незмінний record: після створення його не можна "зіпсувати".
 */
public record MatchPlayerStat(PlayerId playerId, int kills, int deaths, int assists,
                              int combatScore, int deltaRR, TierStatus tierStatus) {
    public MatchPlayerStat {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(tierStatus, "tierStatus");
        if (kills < 0 || deaths < 0 || assists < 0 || combatScore < 0) {
            throw new DomainException("INVALID_PLAYER_STAT",
                "kills, deaths, assists and combatScore must be non-negative");
        }
    }
}
