package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;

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
        Optional<String> forgetId(SourceSystem source, ExternalId externalId);

        /**
         * Takes a Keycloak user out of the list.
         *
         * @param userId the ID of the user
         * @return the ID of the entry that is gone, or empty when the list had none for the user
         */
        Optional<String> forgetUser(UserId userId);
    }

    private final Store store;
    private final SourceAccess sources;
    private final OrgUnitAccess access;

    /**
     * Creates the service.
     *
     * @param store the list of the removed IDs of the realm
     * @param sources tells whether the caller may write for a system
     * @param access tells whether the caller may write for an org unit
     */
    public RemovedIdService(Store store, SourceAccess sources,
            OrgUnitAccess access) {
        this.store = store;
        this.sources = sources;
        this.access = access;
    }

    /**
     * Allows an ID of a system again, or a Keycloak user whose person was erased. The request names one of them.
     *
     * @param source the name of the system, or null for a user
     * @param externalId the ID in that system, or null for a user
     * @param userId the ID of the user, or null for an ID of a system
     * @return the ID of the entry of the list that is gone. It tells nothing about the person.
     * @throws FuhitoException when a value is bad, the request names both, the caller may not write for the system,
     *         or the list has no such entry
     */
    public String allowAgain(SourceSystem source, ExternalId externalId, String userId) {
        access.requireWholeRealm();
        if (userId == null) {
            return allowId(source, externalId);
        }
        if (source != null || externalId != null) {
            throw FuhitoException.invalidValue("invalid.not_together",
                    Map.of("field", "userId", "otherField", source != null ? "source" : "externalId"));
        }
        UserId user = new UserId(Checks.unpaddedText("userId", Checks.optionalText("userId", userId)));
        return store.forgetUser(user).orElseThrow(() -> FuhitoException.notFound("person.user_not_erased",
                Map.of("userId", user)));
    }

    private String allowId(SourceSystem source, ExternalId externalId) {
        SourceSystem system = Checks.requiredValue("source", source);
        ExternalId value = Checks.requiredValue("externalId", externalId);
        sources.requireAllowed(system);
        return store.forgetId(system, value).orElseThrow(() -> FuhitoException.notFound("external_id.not_removed",
                Map.of("source", system, "externalId", value)));
    }
}
