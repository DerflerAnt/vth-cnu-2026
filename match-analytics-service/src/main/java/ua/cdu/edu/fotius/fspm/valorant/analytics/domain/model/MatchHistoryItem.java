package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

/**
 * Read-model для історії матчів: плоский рядок "матч + результат одного гравця".
 * Це не агрегат (немає поведінки та інваріантів) — лише зручна форма для читання.
 */
public record MatchHistoryItem(MatchId matchId, String mapName, MatchResult result,
                               int deltaRR, TierStatus tierStatus) {
}
