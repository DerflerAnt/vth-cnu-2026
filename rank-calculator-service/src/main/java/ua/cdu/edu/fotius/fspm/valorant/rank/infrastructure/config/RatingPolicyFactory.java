package ua.cdu.edu.fotius.fspm.valorant.rank.infrastructure.config;

import io.micronaut.context.annotation.Factory;
import jakarta.inject.Singleton;
import ua.cdu.edu.fotius.fspm.valorant.rank.domain.RatingWeights;

/**
 * DI-фабрика: надає чистий доменний Value Object RatingWeights у контекст Micronaut,
 * зберігаючи шар domain вільним від фреймворкових анотацій.
 */
@Factory
public class RatingPolicyFactory {

    @Singleton
    public RatingWeights ratingWeights(RatingPolicyProperties properties) {
        return properties.toDomainWeights();
    }
}
