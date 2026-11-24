package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RankGatewayException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway.RankGateway;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.TierStatus;

/** АДАПТЕР до rank-calculator-service. */
@Singleton
public class RankCalculatorGateway implements RankGateway {

    private final RankCalculatorClient client;

    @Inject
    public RankCalculatorGateway(RankCalculatorClient client) {
        this.client = client;
    }

    @Override
    public RatingResult calculateRating(RatingRequest r) {
        try {
            var response = client.calculateRating(new RankCalculatorClient.RankCalculationRequest(
                r.isWin(), r.roundMargin(), r.kills(), r.deaths(), r.assists(), r.combatScore(), r.isAfk()));
            return new RatingResult(response.deltaRR(), TierStatus.from(response.tierStatus()));
        } catch (Exception e) {
            throw new RankGatewayException("Could not calculate rating: " + e.getMessage(), e);
        }
    }
}