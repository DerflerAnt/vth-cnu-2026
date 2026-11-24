package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.exceptions.HttpStatusException;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Inject;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.SubmitMatchCommand;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchAlreadySubmittedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchPersistenceException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RankGatewayException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterGatewayException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

/**
 * Тонкий HTTP-адаптер: авторизація, мапінг DTO -> доменні типи, виклик сервісу,
 * мапінг винятків -> HTTP-коди. Жодного SQL і жодної бізнес-логіки.
 */
@Controller("/api/v1/matches")
public class MatchController {

    private static final Logger log = LoggerFactory.getLogger(MatchController.class);

    private final MatchApplicationService matchService;

    @Inject
    public MatchController(MatchApplicationService matchService) {
        this.matchService = matchService;
    }

    @Serdeable public record MatchSubmissionRequest(String rosterId, String playerId, String mapName, boolean isWin, int roundMargin, int kills, int deaths, int assists, int combatScore, boolean isAfk) {}
    @Serdeable public record MatchSubmissionResponse(String matchId, int deltaRR, String tierStatus) {}
    @Serdeable public record MatchHistoryItemDto(String matchId, String mapName, String result, int deltaRR, String tierStatus) {}

    @ExecuteOn(TaskExecutors.BLOCKING)
    @Post("/submit")
    public MatchSubmissionResponse submitMatch(@Body MatchSubmissionRequest request,
                                               @Header("Authorization") Optional<String> authHeader) {
        log.info("POST /matches/submit - rosterId={}, playerId={}, map={}, isWin={}",
            request.rosterId(), request.playerId(), request.mapName(), request.isWin());

        String token = authHeader
            .filter(h -> !h.isBlank() && h.startsWith("Bearer "))
            .orElseThrow(() -> {
                log.warn("POST /matches/submit - missing or invalid Authorization header, rejecting");
                return new HttpStatusException(HttpStatus.UNAUTHORIZED, "Missing or invalid Bearer token");
            });

        try {
            var result = matchService.submitMatch(new SubmitMatchCommand(
                new RosterId(request.rosterId()), new PlayerId(request.playerId()), request.mapName(),
                request.isWin(), request.roundMargin(), request.kills(), request.deaths(),
                request.assists(), request.combatScore(), request.isAfk(), token));
            return new MatchSubmissionResponse(result.matchId().value(), result.deltaRR(), result.tierStatus().name());
        } catch (RuntimeException e) {
            throw toHttp(e);
        }
    }

    @Get("/history/{playerId}")
    public HttpResponse<List<MatchHistoryItemDto>> getMatchHistory(String playerId) {
        log.info("GET /matches/history/{}", playerId);
        try {
            List<MatchHistoryItemDto> history = matchService.getHistory(new PlayerId(playerId)).stream()
                .map(i -> new MatchHistoryItemDto(i.matchId().value(), i.mapName(), i.result().name(),
                    i.deltaRR(), i.tierStatus().name()))
                .toList();
            return HttpResponse.ok(history);
        } catch (DomainException e) {
            throw toHttp(e);
        }
    }

    /** Єдине місце мапінгу винятків у HTTP-коди. Підкласи — перед DomainException. */
    private static RuntimeException toHttp(RuntimeException e) {
        return switch (e) {
            case MatchAlreadySubmittedException ex -> new HttpStatusException(HttpStatus.CONFLICT, ex.getMessage());
            case DomainException ex -> new HttpStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            case RosterGatewayException ex -> new HttpStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            case RankGatewayException ex -> new HttpStatusException(HttpStatus.BAD_GATEWAY, ex.getMessage());
            case MatchPersistenceException ex -> new HttpStatusException(HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage());
            default -> e;
        };
    }
}