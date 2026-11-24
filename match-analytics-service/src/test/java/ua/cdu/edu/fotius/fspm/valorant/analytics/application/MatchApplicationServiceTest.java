package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchAlreadySubmittedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchPersistenceException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RankGatewayException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterAlreadyArchivedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterNotLockedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway.RankGateway;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway.RosterGateway;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryItem;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.TierStatus;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;

/**
 * Юніт-тест application service зі СТАБАМИ портів: без Micronaut, БД і HTTP.
 * Це і є головна вигода Hexagonal Architecture — оркестрацію перевіряємо ізольовано.
 * Усі стаби пишуть у спільний журнал `calls`, щоб перевіряти ПОРЯДОК викликів.
 */
class MatchApplicationServiceTest {

    private static final String AUTH = "Bearer test-token";

    private List<String> calls;
    private StubRosterGateway roster;
    private StubRankGateway rank;
    private StubMatchRepository repository;
    private MatchApplicationService service;

    @BeforeEach
    void setUp() {
        calls = new ArrayList<>();
        roster = new StubRosterGateway(calls);
        rank = new StubRankGateway(calls);
        repository = new StubMatchRepository(calls);
        service = new MatchApplicationService(repository, roster, rank);
    }

    // ---------- допоміжні методи ----------

    private static SubmitMatchCommand command(int roundMargin, String mapName) {
        return new SubmitMatchCommand(new RosterId("r-101"), new PlayerId("p-001"), mapName,
            true, roundMargin, 22, 12, 5, 310, false, AUTH);
    }

    private static SubmitMatchCommand command() {
        return command(5, "Ascent");
    }

    // ---------- сценарії ----------

    @Test
    @DisplayName("Базовий сценарій: LOCKED ростер -> рейтинг -> архівація -> збереження")
    void submitsMatchHappyPath() {
        roster.status = "LOCKED";
        rank.result = new RankGateway.RatingResult(25, TierStatus.PROMOTED);

        SubmitMatchResult result = service.submitMatch(command());

        assertEquals(25, result.deltaRR());
        assertEquals(TierStatus.PROMOTED, result.tierStatus());

        assertEquals(1, repository.saved.size());
        Match saved = repository.saved.get(0);
        assertEquals(result.matchId(), saved.getId());
        assertEquals("r-101", saved.getRosterId().value());
        assertEquals("Ascent", saved.getMapName());
        assertEquals(MatchResult.WIN, saved.getResult());
        assertEquals(1, saved.getPlayers().size());
        var stat = saved.getPlayers().get(0);
        assertEquals("p-001", stat.playerId().value());
        assertEquals(22, stat.kills());
        assertEquals(25, stat.deltaRR());
        assertEquals(TierStatus.PROMOTED, stat.tierStatus());

        assertEquals(AUTH, roster.lastAuthorization); // токен дійшов до roster-service
    }

    @Test
    @DisplayName("Порядок викликів: getRoster -> calculateRating -> archive -> save (без unarchive)")
    void callsPortsInExpectedOrder() {
        service.submitMatch(command());

        assertEquals(List.of("roster.get", "rank.calculate", "roster.archive", "repo.save"), calls);
    }

    @Test
    @DisplayName("ARCHIVED ростер -> MatchAlreadySubmittedException (409), жодних побічних ефектів")
    void rejectsAlreadyArchivedRoster() {
        roster.status = "ARCHIVED";

        assertThrows(MatchAlreadySubmittedException.class, () -> service.submitMatch(command()));

        assertEquals(List.of("roster.get"), calls);
        assertTrue(repository.saved.isEmpty());
    }

    @Test
    @DisplayName("DRAFT ростер -> RosterNotLockedException (400), далі нічого не викликається")
    void rejectsNonLockedRoster() {
        roster.status = "DRAFT";

        var ex = assertThrows(RosterNotLockedException.class, () -> service.submitMatch(command()));

        assertTrue(ex.getMessage().contains("DRAFT"));
        assertEquals(List.of("roster.get"), calls);
    }

    @Test
    @DisplayName("Гонка: archive повертає 'вже заархівовано' -> MatchAlreadySubmittedException, без save і unarchive")
    void archiveRaceConditionMapsToAlreadySubmitted() {
        roster.archiveFailure = new RosterAlreadyArchivedException(new RosterId("r-101"));

        assertThrows(MatchAlreadySubmittedException.class, () -> service.submitMatch(command()));

        assertEquals(List.of("roster.get", "rank.calculate", "roster.archive"), calls);
        assertTrue(repository.saved.isEmpty());
    }

    @Test
    @DisplayName("Компенсація: збій збереження -> unarchive -> MatchPersistenceException (з причиною)")
    void compensatesWithUnarchiveWhenSaveFails() {
        var dbError = new IllegalStateException("db down");
        repository.saveFailure = dbError;

        var ex = assertThrows(MatchPersistenceException.class, () -> service.submitMatch(command()));

        assertSame(dbError, ex.getCause());
        assertTrue(ex.getMessage().contains("db down"));
        assertEquals(
            List.of("roster.get", "rank.calculate", "roster.archive", "repo.save", "roster.unarchive"), calls);
        assertEquals(AUTH, roster.lastAuthorization);
    }

    @Test
    @DisplayName("Збій компенсації не маскує первинну помилку збереження")
    void compensationFailureDoesNotHidePersistenceError() {
        repository.saveFailure = new IllegalStateException("db down");
        roster.unarchiveFailure = new RuntimeException("roster service down");

        var ex = assertThrows(MatchPersistenceException.class, () -> service.submitMatch(command()));

        assertEquals("db down", ex.getCause().getMessage());
        assertEquals("roster.unarchive", calls.get(calls.size() - 1));
    }

    @Test
    @DisplayName("Некоректні дані (roundMargin=0): агрегат відхиляє ДО архівації ростера")
    void invalidMatchIsRejectedBeforeArchiving() {
        var ex = assertThrows(DomainException.class, () -> service.submitMatch(command(0, "Ascent")));

        assertEquals("INVALID_ROUND_MARGIN", ex.getCode());
        assertEquals(List.of("roster.get", "rank.calculate"), calls); // archive не викликався
        assertTrue(repository.saved.isEmpty());
    }

    @Test
    @DisplayName("Збій rank-calculator: ростер не архівується, матч не зберігається")
    void rankFailureHasNoSideEffects() {
        rank.failure = new RankGatewayException("rank down", null);

        assertThrows(RankGatewayException.class, () -> service.submitMatch(command()));

        assertEquals(List.of("roster.get", "rank.calculate"), calls);
        assertTrue(repository.saved.isEmpty());
    }

    @Test
    @DisplayName("getHistory делегує репозиторію")
    void getHistoryDelegatesToRepository() {
        var item = new MatchHistoryItem(
            new ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId("m-1"),
            "Bind", MatchResult.LOSS, -10, TierStatus.MAINTAINED);
        repository.history = List.of(item);

        var result = service.getHistory(new PlayerId("p-001"));

        assertEquals(List.of(item), result);
        assertEquals("p-001", repository.lastHistoryPlayer.value());
        assertInstanceOf(List.class, result);
    }

    // ---------- стаби портів ----------

    static class StubRosterGateway implements RosterGateway {
        private final List<String> calls;
        String status = "LOCKED";
        String lastAuthorization;
        RuntimeException archiveFailure;
        RuntimeException unarchiveFailure;

        StubRosterGateway(List<String> calls) { this.calls = calls; }

        @Override
        public RosterSnapshot getRoster(RosterId rosterId, String authorization) {
            calls.add("roster.get");
            lastAuthorization = authorization;
            return new RosterSnapshot(rosterId, status);
        }

        @Override
        public void archive(RosterId rosterId, String authorization) {
            calls.add("roster.archive");
            lastAuthorization = authorization;
            if (archiveFailure != null) throw archiveFailure;
        }

        @Override
        public void unarchive(RosterId rosterId, String authorization) {
            calls.add("roster.unarchive");
            lastAuthorization = authorization;
            if (unarchiveFailure != null) throw unarchiveFailure;
        }
    }

    static class StubRankGateway implements RankGateway {
        private final List<String> calls;
        RatingResult result = new RatingResult(20, TierStatus.MAINTAINED);
        RuntimeException failure;

        StubRankGateway(List<String> calls) { this.calls = calls; }

        @Override
        public RatingResult calculateRating(RatingRequest request) {
            calls.add("rank.calculate");
            if (failure != null) throw failure;
            return result;
        }
    }

    static class StubMatchRepository implements MatchRepository {
        private final List<String> calls;
        final List<Match> saved = new ArrayList<>();
        RuntimeException saveFailure;
        List<MatchHistoryItem> history = List.of();
        PlayerId lastHistoryPlayer;

        StubMatchRepository(List<String> calls) { this.calls = calls; }

        @Override
        public void save(Match match) {
            calls.add("repo.save");
            if (saveFailure != null) throw saveFailure;
            saved.add(match);
        }

        @Override
        public List<MatchHistoryItem> findHistoryByPlayer(PlayerId playerId) {
            lastHistoryPlayer = playerId;
            return history;
        }
    }
}
