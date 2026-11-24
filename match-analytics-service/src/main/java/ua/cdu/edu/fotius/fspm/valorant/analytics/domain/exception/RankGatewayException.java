package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

/** Rank-calculator-service недоступний або повернув некоректну відповідь. */
public class RankGatewayException extends RuntimeException {
    public RankGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}