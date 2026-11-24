package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository;

import java.util.List;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryItem;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;

/**
 * ПОРТ (Hexagonal Architecture): домен каже, ЩО йому потрібно від сховища,
 * але не знає, ЯК це зроблено (Jdbi, SQL, PostgreSQL).
 */
public interface MatchRepository {

    /** Атомарно зберігає матч разом зі статистикою всіх гравців (все або нічого). */
    void save(Match match);

    /** Історія матчів гравця, від новіших до старіших. */
    List<MatchHistoryItem> findHistoryByPlayer(PlayerId playerId);
}
