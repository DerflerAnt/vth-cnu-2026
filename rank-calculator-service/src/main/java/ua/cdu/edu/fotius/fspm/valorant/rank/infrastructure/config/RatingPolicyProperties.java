package ua.cdu.edu.fotius.fspm.valorant.rank.infrastructure.config;

import io.micronaut.context.annotation.ConfigurationProperties;
import io.micronaut.core.bind.annotation.Bindable;
import ua.cdu.edu.fotius.fspm.valorant.rank.domain.RatingWeights;

/**
 * Інфраструктурний адаптер конфігурації Micronaut: читає секцію `rating.policy`
 * з application.yml / змінних середовища та перетворює у чистий доменний об'єкт RatingWeights.
 */
@ConfigurationProperties("rating.policy")
public record RatingPolicyProperties(
    @Bindable(defaultValue = "10") int baseRr,
    @Bindable(defaultValue = "300") int mvpCombatScore,
    @Bindable(defaultValue = "2.0") double mvpKdRatio,
    @Bindable(defaultValue = "5") int performanceBonus,
    @Bindable(defaultValue = "-10") int afkPenalty,
    @Bindable(defaultValue = "25") int promotionThreshold,
    @Bindable(defaultValue = "-20") int demotionThreshold
) {
    public RatingWeights toDomainWeights() {
        return new RatingWeights(
            baseRr,
            mvpCombatScore,
            mvpKdRatio,
            performanceBonus,
            afkPenalty,
            promotionThreshold,
            demotionThreshold
        );
    }
}
