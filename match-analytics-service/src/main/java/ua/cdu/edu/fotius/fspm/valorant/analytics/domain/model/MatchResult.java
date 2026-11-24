package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

/** Результат матчу. Назви збігаються зі значеннями колонки matches.result ("WIN"/"LOSS"). */
public enum MatchResult {
    WIN,
    LOSS;

    public static MatchResult fromWin(boolean isWin) {
        return isWin ? WIN : LOSS;
    }
}
