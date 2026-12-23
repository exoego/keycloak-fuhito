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
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.JpaAssignmentStore;
import net.exoego.keycloak.fuhito.jpa.JpaPeriodOfServiceStore;
import net.exoego.keycloak.fuhito.jpa.JpaOrgUnitStore;
import net.exoego.keycloak.fuhito.jpa.JpaRefItemStore;
import net.exoego.keycloak.fuhito.service.Member;
import net.exoego.keycloak.fuhito.service.MembershipService;
import net.exoego.keycloak.fuhito.service.UnitDays;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.ProtocolMapperModel;
import org.keycloak.models.UserSessionModel;
import org.keycloak.protocol.oidc.mappers.OIDCAttributeMapperHelper;
import org.keycloak.provider.ProviderConfigProperty;

/**
 * Adds the assignments of the user that hold today to tokens.
 * An application can then read where the user works with no extra call.
 */
public class AssignmentsProtocolMapper extends EntryListMapper {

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
        CONFIG.add(limitSetting());
    }

    /**
     * Creates the mapper.
     */
    public AssignmentsProtocolMapper() {
        super(DEFAULT_CLAIM, "assignments");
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
    List<Map<String, Object>> readEntries(KeycloakSession own, UserSessionModel userSession, Locale language,
            ProtocolMapperModel mapper) {
        boolean staffNumber = Boolean.parseBoolean(mapper.getConfig().get(INCLUDE_STAFF_NUMBER));
        boolean status = Boolean.parseBoolean(mapper.getConfig().get(INCLUDE_STATUS));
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
        putIfPresent(entry, "unitType", RefItemCode.textOf(member.orgUnit().unitType()));
        entry.put("unitCategory", member.orgUnit().unitCategory().name());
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
