package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

/** Матч можна фіксувати лише для ростера у стані LOCKED. */
public class RosterNotLockedException extends DomainException {
    public RosterNotLockedException(RosterId rosterId, String currentStatus) {
        super("ROSTER_NOT_LOCKED",
            "Roster must be LOCKED before match submission (current status: " + currentStatus + ")");
    }
}