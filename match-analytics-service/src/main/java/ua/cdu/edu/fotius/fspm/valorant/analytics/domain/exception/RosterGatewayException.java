package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

/** Roster-service недоступний або відповів помилкою (технічний збій, не бізнес-правило). */
public class RosterGatewayException extends RuntimeException {
    public RosterGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}