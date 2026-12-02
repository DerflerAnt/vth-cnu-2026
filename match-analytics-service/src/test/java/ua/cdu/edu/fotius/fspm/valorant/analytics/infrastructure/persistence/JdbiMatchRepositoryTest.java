package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import io.micronaut.test.annotation.MockBean;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchPlayerStat;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.TierStatus;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

/** Інтеграційний тест адаптера: реальний PostgreSQL (Testcontainers) + Flyway. */
@MicronautTest
class JdbiMatchRepositoryTest {

    @Inject
    MatchRepository repository; // інжектиться ПОРТ, а не конкретний клас

    @MockBean(RankCalculatorClient.class)
    RankCalculatorClient rankClient() { return Mockito.mock(RankCalculatorClient.class); }

    @MockBean(RosterServiceClient.class)
    RosterServiceClient rosterClient() { return Mockito.mock(RosterServiceClient.class); }

    private static MatchPlayerStat stat(String player, int deltaRR, TierStatus tier) {
        return new MatchPlayerStat(new PlayerId(player), 10, 5, 3, 250, deltaRR, tier);
    }

    @Test
    void savesMatchWithAllPlayersAndReturnsHistory() {
        String p1 = "repo-p1-" + System.nanoTime();
        String p2 = "repo-p2-" + System.nanoTime();
        Match match = Match.record(MatchId.generate(), new RosterId("r-repo"), "Ascent", true, 5,
            List.of(stat(p1, 25, TierStatus.PROMOTED), stat(p2, -20, TierStatus.DEMOTED)));

        repository.save(match);

        var h1 = repository.findHistoryByPlayer(new PlayerId(p1));
        var h2 = repository.findHistoryByPlayer(new PlayerId(p2));
        assertEquals(1, h1.size());
        assertEquals(match.getId(), h1.get(0).matchId());
        assertEquals("Ascent", h1.get(0).mapName());
        assertEquals(MatchResult.WIN, h1.get(0).result());
        assertEquals(25, h1.get(0).deltaRR());
        assertEquals(TierStatus.PROMOTED, h1.get(0).tierStatus());
        assertEquals(TierStatus.DEMOTED, h2.get(0).tierStatus());
    }

    @Test
    void returnsEmptyHistoryForUnknownPlayer() {
        assertTrue(repository.findHistoryByPlayer(new PlayerId("nobody-" + System.nanoTime())).isEmpty());
    }

    @Test
    void failedSaveRollsBackWholeTransaction() {
        String p = "repo-rb-" + System.nanoTime();
        MatchId id = MatchId.generate();
        repository.save(Match.record(id, new RosterId("r-rb"), "Bind", false, 3, List.of(stat(p, -10, TierStatus.MAINTAINED))));

        // Той самий id вдруге -> порушення PRIMARY KEY на matches -> відкат усієї транзакції.
        String extra = "repo-rb-extra-" + System.nanoTime();
        Match duplicate = Match.record(id, new RosterId("r-rb"), "Bind", false, 3, List.of(stat(extra, 0, TierStatus.MAINTAINED)));
        assertThrows(Exception.class, () -> repository.save(duplicate));

        assertEquals(1, repository.findHistoryByPlayer(new PlayerId(p)).size());
        assertTrue(repository.findHistoryByPlayer(new PlayerId(extra)).isEmpty());
    }
}
