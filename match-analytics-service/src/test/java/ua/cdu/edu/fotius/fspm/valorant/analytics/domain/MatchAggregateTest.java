package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchPlayerStat;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.TierStatus;

/** Чистий юніт-тест агрегату: без Micronaut, без БД, без HTTP. */
class MatchAggregateTest {

    private static MatchPlayerStat stat(String player) {
        return new MatchPlayerStat(new PlayerId(player), 10, 5, 3, 250, 20, TierStatus.MAINTAINED);
    }

    private static Match record(String map, boolean win, int margin, List<MatchPlayerStat> players) {
        return Match.record(MatchId.generate(), new RosterId("r-1"), map, win, margin, players);
    }

    private static String codeOf(Runnable action) {
        return assertThrows(DomainException.class, action::run).getCode();
    }

    @Test
    void recordsWinningMatch() {
        Match m = record(" Ascent ", true, 5, List.of(stat("p1")));
        assertEquals(MatchResult.WIN, m.getResult());
        assertEquals("Ascent", m.getMapName());
        assertEquals(1, m.getPlayers().size());
    }

    @Test
    void mapsLossFlagToLossResult() {
        assertEquals(MatchResult.LOSS, record("Bind", false, 3, List.of(stat("p1"))).getResult());
    }

    @Test
    void rejectsRoundMarginBelowOne() {
        assertEquals("INVALID_ROUND_MARGIN", codeOf(() -> record("Bind", true, 0, List.of(stat("p1")))));
    }

    @Test
    void rejectsBlankOrTooLongMapName() {
        assertEquals("INVALID_MAP_NAME", codeOf(() -> record(" ", true, 1, List.of(stat("p1")))));
        assertEquals("INVALID_MAP_NAME", codeOf(() -> record("x".repeat(31), true, 1, List.of(stat("p1")))));
    }

    @Test
    void rejectsEmptyPlayers() {
        assertEquals("NO_PLAYERS", codeOf(() -> record("Bind", true, 1, List.of())));
    }

    @Test
    void rejectsDuplicatePlayers() {
        assertEquals("DUPLICATE_PLAYER",
            codeOf(() -> record("Bind", true, 1, List.of(stat("p1"), stat("p1")))));
    }

    @Test
    void rejectsNegativeStats() {
        assertEquals("INVALID_PLAYER_STAT", codeOf(() ->
            new MatchPlayerStat(new PlayerId("p1"), -1, 0, 0, 0, 0, TierStatus.MAINTAINED)));
    }

    @Test
    void valueObjectsRejectBlankAndUnknownValues() {
        assertEquals("INVALID_PLAYER_ID", codeOf(() -> new PlayerId(" ")));
        assertEquals("INVALID_ROSTER_ID", codeOf(() -> new RosterId(null)));
        assertEquals("INVALID_MATCH_ID", codeOf(() -> new MatchId("")));
        assertEquals("INVALID_TIER_STATUS", codeOf(() -> TierStatus.from("UNKNOWN")));
        assertEquals(TierStatus.PROMOTED, TierStatus.from("promoted"));
    }
}
