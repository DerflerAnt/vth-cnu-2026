package ua.cdu.edu.fotius.fspm.valorant.rank.domain;

/**
 * Value Object із коефіцієнтами формули розрахунку рейтингу (RR).
 * Чистий Java-тип без залежностей від фреймворків (Micronaut/Spring).
 */
public record RatingWeights(
    int baseRr,
    int mvpCombatScore,
    double mvpKdRatio,
    int performanceBonus,
    int afkPenalty,
    int promotionThreshold,
    int demotionThreshold
) {
    public RatingWeights {
        if (baseRr < 0) {
            throw new IllegalArgumentException("baseRr cannot be negative");
        }
        if (mvpCombatScore <= 0) {
            throw new IllegalArgumentException("mvpCombatScore must be positive");
        }
        if (mvpKdRatio <= 0.0 || Double.isNaN(mvpKdRatio)) {
            throw new IllegalArgumentException("mvpKdRatio must be positive");
        }
        if (performanceBonus < 0) {
            throw new IllegalArgumentException("performanceBonus cannot be negative");
        }
        if (afkPenalty > 0) {
            throw new IllegalArgumentException("afkPenalty must be zero or negative (e.g. -10)");
        }
        if (promotionThreshold <= demotionThreshold) {
            throw new IllegalArgumentException("promotionThreshold must be greater than demotionThreshold");
        }
    }

    public static RatingWeights defaults() {
        return new RatingWeights(10, 300, 2.0, 5, -10, 25, -20);
    }
}
