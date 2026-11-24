package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

public class RosterNotFoundException extends DomainException {
    public RosterNotFoundException(RosterId rosterId) {
        super("ROSTER_NOT_FOUND", "Roster not found for roster " + rosterId.value());
    }
}