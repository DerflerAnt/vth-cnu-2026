package ua.cdu.edu.fotius.fspm.valorant.rank.domain;

import java.util.Objects;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * Доменний сервіс розрахунку змагального рейтингу (Competitive Rating Policy).
 * Використовує стандартні анотації jakarta.inject без прив'язки до Micronaut API.
 */
@Singleton
public class CompetitiveRatingPolicy implements RatingPolicy {

    private final RatingWeights weights;

    @Inject
    public CompetitiveRatingPolicy(RatingWeights weights) {
        this.weights = Objects.requireNonNull(weights, "weights must not be null");
    }

    @Override
    public CalculationResult calculate(MatchStats stats) {
        Objects.requireNonNull(stats, "stats must not be null");

        int marginBonus = Math.min(Math.max(stats.roundMargin(), 1), 13);
        int baseDelta = stats.isWin()
            ? (weights.baseRr() + marginBonus)
            : -(weights.baseRr() + marginBonus);

        double kd = stats.deaths() == 0
            ? stats.kills()
            : (double) stats.kills() / stats.deaths();

        int performanceBonus = (stats.combatScore() >= weights.mvpCombatScore() || kd > weights.mvpKdRatio())
            ? weights.performanceBonus()
            : 0;

        int afkAdjustment = stats.isAfk() ? weights.afkPenalty() : 0;
        int finalDelta = baseDelta + performanceBonus + afkAdjustment;

        String tierStatus = "MAINTAINED";
        if (finalDelta >= weights.promotionThreshold()) {
            tierStatus = "PROMOTED";
        } else if (finalDelta <= weights.demotionThreshold()) {
            tierStatus = "DEMOTED";
        }

        return new CalculationResult(finalDelta, tierStatus);
    }

    public RatingWeights weights() {
        return weights;
    }
}
