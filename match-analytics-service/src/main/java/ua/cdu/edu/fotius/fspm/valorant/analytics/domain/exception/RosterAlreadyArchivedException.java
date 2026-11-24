package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

/** Сигнал від RosterGateway: ростер уже архівований (race condition при архівації). */
public class RosterAlreadyArchivedException extends DomainException {
    public RosterAlreadyArchivedException(RosterId rosterId) {
        super("ROSTER_ALREADY_ARCHIVED", "Roster " + rosterId.value() + " is already archived");
    }
}