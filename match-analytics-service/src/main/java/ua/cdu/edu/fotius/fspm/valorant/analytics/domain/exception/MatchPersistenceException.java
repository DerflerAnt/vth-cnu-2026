package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

/** Не вдалося зберегти матч у БД (після компенсації архівації). */
public class MatchPersistenceException extends RuntimeException {
    public MatchPersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}