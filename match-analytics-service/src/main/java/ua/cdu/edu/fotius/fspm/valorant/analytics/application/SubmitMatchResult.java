package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.TierStatus;

public record SubmitMatchResult(MatchId matchId, int deltaRR, TierStatus tierStatus) {
}