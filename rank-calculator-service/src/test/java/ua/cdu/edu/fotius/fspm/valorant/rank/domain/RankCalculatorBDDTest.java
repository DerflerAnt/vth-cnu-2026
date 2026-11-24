package ua.cdu.edu.fotius.fspm.valorant.rank.domain;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.rank.infrastructure.rest.RankController;

import static org.junit.jupiter.api.Assertions.*;

@MicronautTest
@DisplayName("Competitive Rating Policy & Endpoint Validation (ua.cdu.edu.fotius.fspm.valorant)")
class RankCalculatorBDDTest {

    @Inject
    RatingPolicy policy;

    @Inject
    @Client("/")
    HttpClient client;

    @Nested
    @DisplayName("GIVEN a Victory match")
    class VictoryTests {
        @Test
        @DisplayName("WHEN player has MVP combat score (>=300) THEN applies +5 performance bonus")
        void testWinWithMvpBonus() {
            var stats = new RatingPolicy.MatchStats(true, 8, 24, 10, 5, 320, false);
            var result = policy.calculate(stats);
            assertEquals(23, result.deltaRR());
            assertEquals("MAINTAINED", result.tierStatus());
        }

        @Test
        @DisplayName("WHEN large round margin + MVP bonus >= 25 THEN tierStatus is PROMOTED")
        void testWinTriggersPromotion() {
            var payload = new RankController.RankCalculationRequest(true, 10, 25, 10, 6, 310, false);
            var req = HttpRequest.POST("/internal/v1/calculate-rating", payload);
            var res = client.toBlocking().exchange(req, RankController.RankCalculationResponse.class);

            assertEquals(HttpStatus.OK, res.getStatus());
            assertNotNull(res.body());
            assertEquals(25, res.body().deltaRR());
            assertEquals("PROMOTED", res.body().tierStatus());
        }

        @Test
        @DisplayName("WHEN roundMargin is out of bounds (>13) THEN endpoint returns 400 Bad Request")
        void testEndpointRejectsInvalidRoundMargin() {
            var invalidPayload = new RankController.RankCalculationRequest(true, 20, 15, 10, 4, 250, false);
            var req = HttpRequest.POST("/internal/v1/calculate-rating", invalidPayload);

            var ex = assertThrows(HttpClientResponseException.class,
                    () -> client.toBlocking().exchange(req, String.class));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        }
    }

    @Nested
    @DisplayName("GIVEN a Loss or AFK match")
    class LossAndPenaltyTests {
        @Test
        @DisplayName("WHEN heavy loss with AFK THEN applies penalty and DEMOTED status")
        void testLossWithAfkTriggersDemotion() {
            var stats = new RatingPolicy.MatchStats(false, 5, 4, 15, 2, 110, true);
            var result = policy.calculate(stats);
            assertEquals(-25, result.deltaRR());
            assertEquals("DEMOTED", result.tierStatus());
        }

        @Test
        @DisplayName("WHEN deaths exceed 24 in regulation match THEN endpoint returns 400 IMPOSSIBLE_MATCH_STATS")
        void testEndpointRejectsImpossibleDeaths() {
            var invalidPayload = new RankController.RankCalculationRequest(false, 3, 10, 25, 2, 180, false);
            var req = HttpRequest.POST("/internal/v1/calculate-rating", invalidPayload);

            var ex = assertThrows(HttpClientResponseException.class,
                    () -> client.toBlocking().exchange(req, String.class));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        }
    }
}
