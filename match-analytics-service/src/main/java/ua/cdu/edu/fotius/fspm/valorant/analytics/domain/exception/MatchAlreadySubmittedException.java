package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

/** Для цього ростера матч уже зафіксовано (ростер ARCHIVED). */
public class MatchAlreadySubmittedException extends DomainException {
    public MatchAlreadySubmittedException(RosterId rosterId) {
        super("MATCH_ALREADY_SUBMITTED", "Match already submitted for roster " + rosterId.value());
    }
}