package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

/** Вхідні дані use case "зафіксувати матч" (без HTTP-деталей, окрім токена авторизації). */
public record SubmitMatchCommand(RosterId rosterId, PlayerId playerId, String mapName, boolean isWin,
                                 int roundMargin, int kills, int deaths, int assists, int combatScore,
                                 boolean isAfk, String authorization) {
}