package ua.cdu.edu.fotius.fspm.valorant.rank.domain;

@FunctionalInterface
public interface RatingPolicy {

    record MatchStats(
        boolean isWin,
        int roundMargin,
        int kills,
        int deaths,
        int assists,
        int combatScore,
        boolean isAfk
    ) {
        public MatchStats {
            if (roundMargin < 1 || roundMargin > 13) {
                throw new IllegalArgumentException("roundMargin must be between 1 and 13");
            }
            if (kills < 0 || deaths < 0 || assists < 0 || combatScore < 0) {
                throw new IllegalArgumentException("Match statistics cannot be negative");
            }
        }
    }

    record CalculationResult(int deltaRR, String tierStatus) {}

    CalculationResult calculate(MatchStats stats);
}
