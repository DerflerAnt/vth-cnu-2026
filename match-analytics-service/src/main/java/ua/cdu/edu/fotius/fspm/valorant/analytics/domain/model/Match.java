package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

/**
 * Aggregate Root: зафіксований матч разом зі статистикою гравців.
 * Зовні змінювати його можна лише через фабрику {@link #record}, яка гарантує інваріанти.
 */
public class Match {
    public static final int MAX_MAP_NAME_LENGTH = 30; // = matches.map_name VARCHAR(30)

    private final MatchId id;
    private final RosterId rosterId;
    private final String mapName;
    private final MatchResult result;
    private final int roundMargin;
    private final List<MatchPlayerStat> players;

    private Match(MatchId id, RosterId rosterId, String mapName, MatchResult result,
                  int roundMargin, List<MatchPlayerStat> players) {
        this.id = id;
        this.rosterId = rosterId;
        this.mapName = mapName;
        this.result = result;
        this.roundMargin = roundMargin;
        this.players = players;
    }

    public static Match record(MatchId id, RosterId rosterId, String mapName, boolean isWin,
                               int roundMargin, List<MatchPlayerStat> players) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rosterId, "rosterId");

        if (mapName == null || mapName.isBlank()) {
            throw new DomainException("INVALID_MAP_NAME", "Map name is required");
        }
        String trimmedMap = mapName.trim();
        if (trimmedMap.length() > MAX_MAP_NAME_LENGTH) {
            throw new DomainException("INVALID_MAP_NAME",
                "Map name cannot exceed " + MAX_MAP_NAME_LENGTH + " characters");
        }
        if (roundMargin < 1) {
            throw new DomainException("INVALID_ROUND_MARGIN", "roundMargin must be at least 1");
        }
        if (players == null || players.isEmpty()) {
            throw new DomainException("NO_PLAYERS", "Match must have at least one player");
        }
        var seen = new HashSet<PlayerId>();
        for (MatchPlayerStat stat : players) {
            if (!seen.add(stat.playerId())) {
                throw new DomainException("DUPLICATE_PLAYER",
                    "Player " + stat.playerId().value() + " is listed more than once");
            }
        }

        return new Match(id, rosterId, trimmedMap, MatchResult.fromWin(isWin), roundMargin, List.copyOf(players));
    }

    public MatchId getId() { return id; }
    public RosterId getRosterId() { return rosterId; }
    public String getMapName() { return mapName; }
    public MatchResult getResult() { return result; }
    public int getRoundMargin() { return roundMargin; }
    public List<MatchPlayerStat> getPlayers() { return players; }
}
