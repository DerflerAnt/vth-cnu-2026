package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client;

import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterAlreadyArchivedException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterGatewayException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.RosterNotFoundException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.gateway.RosterGateway;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;

/** АДАПТЕР: перетворює HTTP-клієнт roster-service та його помилки на мову домену. */
@Singleton
public class RosterServiceGateway implements RosterGateway {

    private final RosterServiceClient client;

    @Inject
    public RosterServiceGateway(RosterServiceClient client) {
        this.client = client;
    }

    @Override
    public RosterSnapshot getRoster(RosterId rosterId, String authorization) {
        try {
            var response = client.getRoster(rosterId.value(), authorization);
            return new RosterSnapshot(rosterId, response.status());
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 404) {
                throw new RosterNotFoundException(rosterId);
            }
            throw new RosterGatewayException(
                "Could not verify roster status for roster " + rosterId.value() + ": " + e.getMessage(), e);
        } catch (Exception e) {
            throw new RosterGatewayException(
                "Could not verify roster status for roster " + rosterId.value() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void archive(RosterId rosterId, String authorization) {
        try {
            client.archiveRoster(rosterId.value(), authorization);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 409) {
                throw new RosterAlreadyArchivedException(rosterId);
            }
            throw new RosterGatewayException(
                "Failed to archive roster " + rosterId.value() + ": " + e.getMessage(), e);
        } catch (Exception e) {
            throw new RosterGatewayException(
                "Failed to archive roster " + rosterId.value() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void unarchive(RosterId rosterId, String authorization) {
        try {
            client.unarchiveRoster(rosterId.value(), authorization);
        } catch (Exception e) {
            throw new RosterGatewayException(
                "Failed to unarchive roster " + rosterId.value() + ": " + e.getMessage(), e);
        }
    }
}