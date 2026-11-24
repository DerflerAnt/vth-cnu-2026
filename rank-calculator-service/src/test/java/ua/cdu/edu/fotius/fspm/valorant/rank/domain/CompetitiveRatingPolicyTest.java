package ua.cdu.edu.fotius.fspm.valorant.rank.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Чистий юніт-тест доменної логіки CompetitiveRatingPolicy та RatingWeights
 * (без підняття контексту Micronaut та HTTP-сервера).
 */
class CompetitiveRatingPolicyTest {

    @Test
    @DisplayName("Default weights match standard competitive formula")
    void defaultWeightsFormula() {
        var policy = new CompetitiveRatingPolicy(RatingWeights.defaults());

        // Win: base 10 + margin 5 + high K/D bonus (15/5 = 3.0 > 2.0 -> +5) = +20 -> MAINTAINED
        var winResult = policy.calculate(new RatingPolicy.MatchStats(true, 5, 15, 5, 4, 220, false));
        assertEquals(20, winResult.deltaRR());
        assertEquals("MAINTAINED", winResult.tierStatus());

        // Loss with MVP cushioning: -(10 + 10) + 5 (combatScore 305 >= 300) = -15 -> MAINTAINED (above -20)
        var cushionedLoss = policy.calculate(new RatingPolicy.MatchStats(false, 10, 20, 15, 3, 305, false));
        assertEquals(-15, cushionedLoss.deltaRR());
        assertEquals("MAINTAINED", cushionedLoss.tierStatus());
    }

    @Test
    @DisplayName("Custom tournament weights change bonus, AFK penalty and promotion/demotion thresholds")
    void customWeightsChangeCalculation() {
        var tournamentWeights = new RatingWeights(
            15,   // baseRr
            250,  // lower mvpCombatScore threshold
            1.5,  // lower mvpKdRatio threshold
            10,   // double performanceBonus
            -25,  // stricter afkPenalty
            30,   // higher promotionThreshold
            -15   // stricter demotionThreshold
        );
        var policy = new CompetitiveRatingPolicy(tournamentWeights);

        // Win: 15 + 6 + 10 (combatScore 260 >= 250) = 31 >= 30 -> PROMOTED
        var res = policy.calculate(new RatingPolicy.MatchStats(true, 6, 14, 10, 5, 260, false));
        assertEquals(31, res.deltaRR());
        assertEquals("PROMOTED", res.tierStatus());

        // Win but AFK: 15 + 2 + 0 - 25 = -8 -> MAINTAINED
        var afkWin = policy.calculate(new RatingPolicy.MatchStats(true, 2, 5, 10, 1, 100, true));
        assertEquals(-8, afkWin.deltaRR());
        assertEquals("MAINTAINED", afkWin.tierStatus());

        // Small loss: -(15 + 1) = -16 <= -15 -> DEMOTED
        var smallLoss = policy.calculate(new RatingPolicy.MatchStats(false, 1, 8, 12, 3, 150, false));
        assertEquals(-16, smallLoss.deltaRR());
        assertEquals("DEMOTED", smallLoss.tierStatus());
    }

    @Test
    @DisplayName("Zero deaths treats K/D as equal to kills without division by zero")
    void zeroDeathsUsesKillsAsKd() {
        var policy = new CompetitiveRatingPolicy(RatingWeights.defaults());
        // kills=3, deaths=0 -> kd=3.0 > 2.0 -> +5 bonus; base 10 + 13 + 5 = 28 -> PROMOTED
        var flawless = policy.calculate(new RatingPolicy.MatchStats(true, 13, 3, 0, 2, 150, false));
        assertEquals(28, flawless.deltaRR());
        assertEquals("PROMOTED", flawless.tierStatus());
    }

    @Test
    @DisplayName("RatingWeights rejects invalid configuration invariants")
    void rejectsInvalidWeights() {
        assertThrows(IllegalArgumentException.class,
            () -> new RatingWeights(-1, 300, 2.0, 5, -10, 25, -20));
        assertThrows(IllegalArgumentException.class,
            () -> new RatingWeights(10, 0, 2.0, 5, -10, 25, -20));
        assertThrows(IllegalArgumentException.class,
            () -> new RatingWeights(10, 300, 0.0, 5, -10, 25, -20));
        assertThrows(IllegalArgumentException.class,
            () -> new RatingWeights(10, 300, 2.0, -5, -10, 25, -20));
        assertThrows(IllegalArgumentException.class,
            () -> new RatingWeights(10, 300, 2.0, 5, 10, 25, -20));
        assertThrows(IllegalArgumentException.class,
            () -> new RatingWeights(10, 300, 2.0, 5, -10, -20, -10));
    }
}
