package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

/**
 * ПОРТ до зовнішнього roster-service. Домен не знає про HTTP: помилки передаються доменними винятками
 * (RosterNotFoundException, RosterAlreadyArchivedException, RosterGatewayException).
 */
public interface RosterGateway {

    /** Мінімальний зріз ростера, потрібний цьому контексту (Anti-Corruption Layer). */
    record RosterSnapshot(RosterId id, String status) {
        public boolean isLocked() { return "LOCKED".equals(status); }
        public boolean isArchived() { return "ARCHIVED".equals(status); }
    }

    RosterSnapshot getRoster(RosterId rosterId, String authorization);

    void archive(RosterId rosterId, String authorization);

    void unarchive(RosterId rosterId, String authorization);
}