package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchAlreadySubmittedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchPersistenceException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterAlreadyArchivedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterNotLockedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway.RankGateway;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway.RosterGateway;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryItem;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchPlayerStat;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;

/**
 * Application Service: оркеструє use cases, але сам не містить SQL, HTTP чи бізнес-правил агрегату.
 * Залежить лише від портів (інтерфейсів) — тому його легко тестувати зі стабами.
 */
@Singleton
public class MatchApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchApplicationService.class);

    private final MatchRepository matchRepository;
    private final RosterGateway rosterGateway;
    private final RankGateway rankGateway;

    @Inject
    public MatchApplicationService(MatchRepository matchRepository, RosterGateway rosterGateway,
                                   RankGateway rankGateway) {
        this.matchRepository = matchRepository;
        this.rosterGateway = rosterGateway;
        this.rankGateway = rankGateway;
    }

    public SubmitMatchResult submitMatch(SubmitMatchCommand cmd) {
        // 1. Fail-fast: ростер має бути LOCKED
        var roster = rosterGateway.getRoster(cmd.rosterId(), cmd.authorization());
        if (roster.isArchived()) {
            throw new MatchAlreadySubmittedException(cmd.rosterId());
        }
        if (!roster.isLocked()) {
            throw new RosterNotLockedException(cmd.rosterId(), roster.status());
        }

        // 2. Розрахунок рейтингу (зовнішній сервіс)
        var rating = rankGateway.calculateRating(new RankGateway.RatingRequest(
            cmd.isWin(), cmd.roundMargin(), cmd.kills(), cmd.deaths(), cmd.assists(),
            cmd.combatScore(), cmd.isAfk()));
        log.info("submitMatch - rank calc: deltaRR={}, tierStatus={}", rating.deltaRR(), rating.tierStatus());

        // 3. Будуємо агрегат ДО побічних ефектів: інваріанти Match перевіряються до архівації ростера
        Match match = Match.record(MatchId.generate(), cmd.rosterId(), cmd.mapName(), cmd.isWin(),
            cmd.roundMargin(),
            List.of(new MatchPlayerStat(cmd.playerId(), cmd.kills(), cmd.deaths(), cmd.assists(),
                cmd.combatScore(), rating.deltaRR(), rating.tierStatus())));

        // 4. Архівуємо ростер ПЕРШИМ (поза транзакцією БД): якщо не вийшло — матч не зберігається
        try {
            rosterGateway.archive(cmd.rosterId(), cmd.authorization());
            log.info("submitMatch - roster {} archived", cmd.rosterId().value());
        } catch (RosterAlreadyArchivedException e) {
            log.warn("submitMatch - roster {} already archived (race)", cmd.rosterId().value());
            throw new MatchAlreadySubmittedException(cmd.rosterId());
        }

        // 5. Зберігаємо матч; при збої — компенсація (розархівація), щоб можна було повторити
        try {
            matchRepository.save(match);
        } catch (RuntimeException e) {
            compensate(cmd);
            throw new MatchPersistenceException("Failed to persist match: " + e.getMessage(), e);
        }

        log.info("submitMatch - match recorded: matchId={}", match.getId().value());
        return new SubmitMatchResult(match.getId(), rating.deltaRR(), rating.tierStatus());
    }

    public List<MatchHistoryItem> getHistory(PlayerId playerId) {
        return matchRepository.findHistoryByPlayer(playerId);
    }

    private void compensate(SubmitMatchCommand cmd) {
        try {
            rosterGateway.unarchive(cmd.rosterId(), cmd.authorization());
            log.info("submitMatch - compensated: roster {} unarchived", cmd.rosterId().value());
        } catch (RuntimeException ex) {
            log.warn("submitMatch - compensation failed for roster {}: {}", cmd.rosterId().value(), ex.getMessage());
        }
    }
}