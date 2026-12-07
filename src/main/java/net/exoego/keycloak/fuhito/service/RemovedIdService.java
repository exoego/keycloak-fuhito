package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;

/**
 * Allows an ID again that a mask or an erase removed, for a person who comes back.
 */
public class RemovedIdService {

    /**
     * The list of the removed IDs of the realm.
     */
    public interface Store {

        /**
         * Takes an ID out of the list.
         *
         * @param source the name of the system
         * @param externalId the ID in that system
         * @return the ID of the entry that is gone, or empty when the list had none for the ID
         */
        Optional<String> forget(String source, String externalId);
    }

    private final Store store;
    private final SourceAccess sources;

    /**
     * Creates the service.
     *
     * @param store the list of the removed IDs of the realm
     * @param sources tells whether the caller may write for a system
     */
    public RemovedIdService(Store store, SourceAccess sources) {
        this.store = store;
        this.sources = sources;
    }

    /**
     * Allows the ID that a system has for a person again. The next write may give it to a person.
     *
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the ID of the entry of the list that is gone. It tells nothing about the person.
     * @throws FuhitoException when a value is bad, the caller may not write for the system, or the list has no such ID
     */
    public String allow(String source, String externalId) {
        String system = Checks.code("source", source);
        String value = ExternalIdService.value(Checks.required("externalId", externalId));
        sources.require(system);
        return store.forget(system, value).orElseThrow(() -> FuhitoException.notFound("external_id.not_removed",
                Map.of("source", system, "externalId", value)));
    }
}
