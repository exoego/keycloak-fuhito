package net.exoego.keycloak.fuhito.keycloak;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.Unchecked;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.JpaAssignmentStore;
import net.exoego.keycloak.fuhito.jpa.JpaPeriodOfServiceStore;
import net.exoego.keycloak.fuhito.jpa.JpaOrgUnitStore;
import net.exoego.keycloak.fuhito.jpa.JpaRefItemStore;
import net.exoego.keycloak.fuhito.service.Member;
import net.exoego.keycloak.fuhito.service.MembershipService;
import net.exoego.keycloak.fuhito.service.UnitDays;
import org.jboss.logging.Logger;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.ClientSessionContext;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.ProtocolMapperContainerModel;
import org.keycloak.models.ProtocolMapperModel;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserSessionModel;
import org.keycloak.models.utils.KeycloakModelUtils;
import org.keycloak.protocol.ProtocolMapperConfigException;
import org.keycloak.protocol.oidc.mappers.AbstractOIDCProtocolMapper;
import org.keycloak.protocol.oidc.mappers.OIDCAccessTokenMapper;
import org.keycloak.protocol.oidc.mappers.OIDCAttributeMapperHelper;
import org.keycloak.protocol.oidc.mappers.OIDCIDTokenMapper;
import org.keycloak.protocol.oidc.mappers.UserInfoTokenMapper;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.representations.AccessToken;
import org.keycloak.representations.IDToken;
import org.keycloak.util.JsonSerialization;

/**
 * Adds the assignments of the user that hold today to tokens.
 * An application can then read where the user works with no extra call.
 */
public class AssignmentsProtocolMapper extends AbstractOIDCProtocolMapper
        implements OIDCAccessTokenMapper, OIDCIDTokenMapper, UserInfoTokenMapper {

    /**
     * The provider ID.
     */
    public static final String ID = "fuhito-assignments-mapper";

    /**
     * The claim name when the mapper has none.
     */
    public static final String DEFAULT_CLAIM = "assignments";

    /**
     * The setting that adds the staff number to each entry.
     */
    public static final String INCLUDE_STAFF_NUMBER = "fuhito.include.staffNumber";

    /**
     * The setting that adds the employment status to each entry.
     */
    public static final String INCLUDE_STATUS = "fuhito.include.status";

    /**
     * The setting with the most bytes that the claim has in an access token or an ID token.
     */
    public static final String MAX_BYTES = "fuhito.max.bytes";

    /**
     * The most bytes of the claim when the mapper has no setting for it.
     * Servers that take 8 KiB of headers by default then still take the token.
     */
    public static final int DEFAULT_MAX_BYTES = 4096;

    private static final Logger LOG = Logger.getLogger(AssignmentsProtocolMapper.class);

    private static final List<ProviderConfigProperty> CONFIG = new ArrayList<>();

    static {
        OIDCAttributeMapperHelper.addTokenClaimNameConfig(CONFIG);
        OIDCAttributeMapperHelper.addIncludeInTokensConfig(CONFIG, AssignmentsProtocolMapper.class);
        CONFIG.add(new ProviderConfigProperty(INCLUDE_STAFF_NUMBER, "Add staff number",
                "Adds the staff number of the period of service to each entry. Every client that gets the token can"
                        + " read it.", ProviderConfigProperty.BOOLEAN_TYPE, "false"));
        CONFIG.add(new ProviderConfigProperty(INCLUDE_STATUS, "Add employment status",
                "Adds the employment status to each entry, for example that the user is on leave. Every client"
                        + " that gets the token can read it.", ProviderConfigProperty.BOOLEAN_TYPE, "false"));
        CONFIG.add(new ProviderConfigProperty(MAX_BYTES, "Maximum size of the claim",
                "The most bytes that the claim may have as JSON. An access token or an ID token gets no claim when it"
                        + " would be larger. The user info response has no limit.",
                ProviderConfigProperty.INTEGER_TYPE, String.valueOf(DEFAULT_MAX_BYTES)));
    }

    /**
     * Creates the mapper.
     */
    public AssignmentsProtocolMapper() {
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayType() {
        return "Org assignments";
    }

    @Override
    public String getDisplayCategory() {
        return TOKEN_MAPPER_CATEGORY;
    }

    @Override
    public String getHelpText() {
        return "Adds the org unit assignments of the user that hold today, with job title, occupation, the work"
                + " location and the cost center that apply, the path of each org unit, and the Keycloak organization"
                + " that it belongs to.";
    }

    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return CONFIG;
    }

    @Override
    public void validateConfig(KeycloakSession session, RealmModel realm, ProtocolMapperContainerModel client,
            ProtocolMapperModel mapperModel) throws ProtocolMapperConfigException {
        maxBytes(mapperModel);
    }

    // The response is a body, so the limit of a header does not apply.
    @Override
    public AccessToken transformUserInfoToken(AccessToken token, ProtocolMapperModel mappingModel,
            KeycloakSession session, UserSessionModel userSession, ClientSessionContext clientSessionCtx) {
        if (OIDCAttributeMapperHelper.includeInUserInfo(mappingModel)) {
            setClaim(token, mappingModel, userSession, session, Integer.MAX_VALUE);
        }
        return token;
    }

    @Override
    protected void setClaim(IDToken token, ProtocolMapperModel mappingModel, UserSessionModel userSession,
            KeycloakSession session, ClientSessionContext clientSessionCtx) {
        try {
            setClaim(token, mappingModel, userSession, session, maxBytes(mappingModel));
        } catch (ProtocolMapperConfigException e) {
            // Keycloak does not check the mappers of a client or a realm that it creates as a whole.
            LOG.errorf("A token of the user with the ID %s has no claim %s. %s", userSession.getUser().getId(),
                    claimName(mappingModel), e.getMessage());
        }
    }

    private static void setClaim(IDToken token, ProtocolMapperModel mappingModel, UserSessionModel userSession,
            KeycloakSession session, int maxBytes) {
        boolean staffNumber = Boolean.parseBoolean(mappingModel.getConfig().get(INCLUDE_STAFF_NUMBER));
        boolean status = Boolean.parseBoolean(mappingModel.getConfig().get(INCLUDE_STATUS));
        String name = claimName(mappingModel);
        Locale locale = session.getContext().resolveLocale(userSession.getUser());
        try {
            // An error of the database rolls its transaction back. In the one of the login, the client would get a
            // token whose session is not stored.
            var claim = KeycloakModelUtils.runJobInTransactionWithResult(session.getKeycloakSessionFactory(),
                    own -> claimEntries(own, userSession, locale, staffNumber, status));
            int bytes = Unchecked.runIo(() -> JsonSerialization.writeValueAsBytes(claim)).length;
            if (bytes > maxBytes) {
                LOG.warnf("A token of the user with the ID %s has no claim %s, because it would have %d bytes and the"
                        + " mapper allows %d.", userSession.getUser().getId(), name, bytes, maxBytes);
                return;
            }
            token.getOtherClaims().put(name, claim);
        } catch (RuntimeException e) {
            LOG.errorf(e, "A token of the user with the ID %s has no claim %s, because the read of the assignments"
                    + " failed.", userSession.getUser().getId(), name);
        }
    }

    private static String claimName(ProtocolMapperModel mapper) {
        String claim = mapper.getConfig().get(OIDCAttributeMapperHelper.TOKEN_CLAIM_NAME);
        return claim == null || claim.isBlank() ? DEFAULT_CLAIM : claim;
    }

    private static int maxBytes(ProtocolMapperModel mapper) throws ProtocolMapperConfigException {
        String bytes = mapper.getConfig() == null ? null : mapper.getConfig().get(MAX_BYTES);
        if (bytes == null || bytes.isBlank()) {
            return DEFAULT_MAX_BYTES;
        }
        if (!bytes.matches("[1-9][0-9]{0,8}")) {
            throw new ProtocolMapperConfigException("The maximum size of the claim must be a whole number of bytes from"
                    + " 1 to 999999999.", "fuhito.max.bytes.invalid");
        }
        return Integer.parseInt(bytes);
    }

    private static List<Map<String, Object>> claimEntries(KeycloakSession own, UserSessionModel userSession,
            Locale language, boolean staffNumber, boolean status) {
        EntityManager em = own.getProvider(JpaConnectionProvider.class).getEntityManager();
        RealmId realmId = new RealmId(userSession.getRealm().getId());
        var orgUnits = new JpaOrgUnitStore(em, realmId);
        MembershipService membership = new MembershipService(new JpaAssignmentStore(em, realmId),
                new JpaPeriodOfServiceStore(em, realmId), orgUnits, new JpaRefItemStore(em, realmId), userId -> true,
                new UnitDays(orgUnits, RealmTime.ruleOrUtc(userSession.getRealm()), Clock.systemUTC()));
        // The provider of organizations reads the realm from the context, and a session of its own starts with none.
        own.getContext().setRealm(own.realms().getRealm(realmId.value()));
        var organizations = new KeycloakOrganizations(own);
        return membership.assignmentsOf(new UserId(userSession.getUser().getId()), null, true).stream()
                .map(member -> {
                    Map<String, Object> entry = claimEntry(member, language, staffNumber, status);
                    organizationOf(member).flatMap(organizations::aliasOf)
                            .ifPresent(alias -> entry.put("organization", alias));
                    return entry;
                })
                .toList();
    }

    // The organization that the org unit links, else the one that the nearest unit above in the default hierarchy
    // links. A rollup unit has no path there.
    private static Optional<OrganizationId> organizationOf(Member member) {
        return Stream.concat(Stream.of(member.orgUnit()), member.orgUnitPath().reversed().stream())
                .map(state -> state.unit().keycloakOrganizationId())
                .filter(Objects::nonNull)
                .findFirst();
    }

    private static Map<String, Object> claimEntry(Member member, Locale language, boolean staffNumber,
            boolean status) {
        Map<String, Object> entry = new LinkedHashMap<>();
        var row = member.assignment();
        entry.put("assignmentId", row.assignmentId().value());
        entry.put("orgUnitId", row.orgUnitId().value());
        entry.put("orgUnitName", member.orgUnit().version().names().valueIn(language).name());
        entry.put("orgUnitPath", member.orgUnitPath().stream()
                .map(unit -> Map.of("id", unit.unit().id().value(), "name",
                        unit.version().names().valueIn(language).name()))
                .toList());
        putIfPresent(entry, "orgUnitCode", OrgUnitCode.textOf(member.orgUnit().version().code()));
        putIfPresent(entry, "jobTitle", RefItemCode.textOf(member.jobTitle()));
        putIfPresent(entry, "occupation", RefItemCode.textOf(member.occupation()));
        putIfPresent(entry, "kind", RefItemCode.textOf(member.kind()));
        putIfPresent(entry, "effectiveWorkLocation", RefItemCode.textOf(member.places().effectiveWorkLocation()));
        putIfPresent(entry, "effectiveCostCenter", RefItemCode.textOf(member.places().effectiveCostCenter()));
        entry.put("head", row.head());
        entry.put("primary", row.primary());
        if (staffNumber) {
            putIfPresent(entry, "staffNumber", StaffNumber.textOf(member.periodOfService().staffNumber()));
        }
        if (status) {
            entry.put("status", member.terms().status().name());
        }
        return entry;
    }

    private static void putIfPresent(Map<String, Object> entry, String key, String value) {
        if (value != null) {
            entry.put(key, value);
        }
    }
}
