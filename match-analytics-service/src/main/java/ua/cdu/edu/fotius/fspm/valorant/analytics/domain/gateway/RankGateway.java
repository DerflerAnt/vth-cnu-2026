package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.TierStatus;

/** ПОРТ до rank-calculator-service. */
public interface RankGateway {

    record RatingRequest(boolean isWin, int roundMargin, int kills, int deaths, int assists,
                         int combatScore, boolean isAfk) {}

    record RatingResult(int deltaRR, TierStatus tierStatus) {}

    RatingResult calculateRating(RatingRequest request);
}