package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence;

import java.util.List;
import java.util.UUID;

import org.jdbi.v3.core.Jdbi;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryItem;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchPlayerStat;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.TierStatus;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;

/** АДАПТЕР порту MatchRepository: єдине місце, де живе SQL для матчів. */
@Singleton
public class JdbiMatchRepository implements MatchRepository {

    private final Jdbi jdbi;

    @Inject
    public JdbiMatchRepository(Jdbi jdbi) {
        this.jdbi = jdbi;
    }

    @Override
    public void save(Match match) {
        // useTransaction: якщо будь-який INSERT впаде — відкотиться ВСЕ (матч і всі гравці).
        jdbi.useTransaction(handle -> {
            handle.createUpdate(
                    "INSERT INTO matches (id, roster_id, map_name, result, round_margin) " +
                    "VALUES (:id, :rid, :map, :res, :margin)")
                .bind("id", match.getId().value())
                .bind("rid", match.getRosterId().value())
                .bind("map", match.getMapName())
                .bind("res", match.getResult().name())
                .bind("margin", match.getRoundMargin())
                .execute();

            for (MatchPlayerStat stat : match.getPlayers()) {
                handle.createUpdate(
                        "INSERT INTO match_players (id, match_id, player_id, kills, deaths, assists, " +
                        "combat_score, delta_rr, tier_status) " +
                        "VALUES (:id, :mid, :pid, :k, :d, :a, :score, :rr, :tier)")
                    .bind("id", UUID.randomUUID().toString())
                    .bind("mid", match.getId().value())
                    .bind("pid", stat.playerId().value())
                    .bind("k", stat.kills())
                    .bind("d", stat.deaths())
                    .bind("a", stat.assists())
                    .bind("score", stat.combatScore())
                    .bind("rr", stat.deltaRR())
                    .bind("tier", stat.tierStatus().name())
                    .execute();
            }
        });
    }

    @Override
    public List<MatchHistoryItem> findHistoryByPlayer(PlayerId playerId) {
        return jdbi.withHandle(handle ->
            handle.createQuery(
                    "SELECT m.id, m.map_name, m.result, mp.delta_rr, mp.tier_status " +
                    "FROM matches m JOIN match_players mp ON m.id = mp.match_id " +
                    "WHERE mp.player_id = :pid ORDER BY m.played_at DESC")
                .bind("pid", playerId.value())
                .map((rs, ctx) -> new MatchHistoryItem(
                    new MatchId(rs.getString("id")),
                    rs.getString("map_name"),
                    MatchResult.valueOf(rs.getString("result")),
                    rs.getInt("delta_rr"),
                    TierStatus.from(rs.getString("tier_status"))
                ))
                .list()
        );
    }
}
