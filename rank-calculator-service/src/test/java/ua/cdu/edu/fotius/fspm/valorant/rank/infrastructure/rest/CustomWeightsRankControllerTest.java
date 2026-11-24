package ua.cdu.edu.fotius.fspm.valorant.rank.infrastructure.rest;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.rank.domain.RatingWeights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Інтеграційний тест DI та @ConfigurationProperties("rating.policy"):
 * перевіряє, що зміна властивостей конфігурації змінює поведінку RankController без правки коду.
 */
@MicronautTest
@Property(name = "rating.policy.base-rr", value = "20")
@Property(name = "rating.policy.performance-bonus", value = "12")
@Property(name = "rating.policy.afk-penalty", value = "-30")
@Property(name = "rating.policy.promotion-threshold", value = "35")
class CustomWeightsRankControllerTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    RatingWeights injectedWeights;

    @Test
    @DisplayName("Binds custom rating.policy properties into RatingWeights and RankController")
    void usesConfiguredWeightsInEndpoint() {
        assertEquals(20, injectedWeights.baseRr());
        assertEquals(12, injectedWeights.performanceBonus());
        assertEquals(-30, injectedWeights.afkPenalty());
        assertEquals(35, injectedWeights.promotionThreshold());

        // Win: base 20 + margin 5 + bonus 12 (combatScore 320 >= 300) = 37 >= 35 -> PROMOTED
        var payload = new RankController.RankCalculationRequest(true, 5, 20, 12, 4, 320, false);
        var res = client.toBlocking().exchange(
            HttpRequest.POST("/internal/v1/calculate-rating", payload),
            RankController.RankCalculationResponse.class
        );

        assertEquals(HttpStatus.OK, res.getStatus());
        assertNotNull(res.body());
        assertEquals(37, res.body().deltaRR());
        assertEquals("PROMOTED", res.body().tierStatus());
    }
}
