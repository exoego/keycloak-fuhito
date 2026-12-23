package net.exoego.keycloak.fuhito.keycloak;

import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.JpaAssignmentStore;
import net.exoego.keycloak.fuhito.jpa.JpaPeriodOfServiceStore;
import net.exoego.keycloak.fuhito.jpa.JpaOrgUnitStore;
import net.exoego.keycloak.fuhito.jpa.JpaRefItemStore;
import net.exoego.keycloak.fuhito.service.MembershipService;
import net.exoego.keycloak.fuhito.service.UnitDays;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import org.jboss.logging.Logger;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.Constants;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.ProtocolMapperContainerModel;
import org.keycloak.models.ProtocolMapperModel;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserSessionModel;
import org.keycloak.protocol.ProtocolMapperConfigException;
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
     * The setting with the keys of the fields that each entry has.
     */
    public static final String CLAIM_FIELDS = "fuhito.claim.fields";

    /**
     * The setting with the IDs of the org units whose assignments are added, with those in the units below them.
     */
    public static final String LIMIT_ORG_UNIT_IDS = "fuhito.limit.orgUnitIds";

    private static final Logger LOG = Logger.getLogger(AssignmentsProtocolMapper.class);

    private static final List<ProviderConfigProperty> CONFIG = new ArrayList<>();

    static {
        OIDCAttributeMapperHelper.addTokenClaimNameConfig(CONFIG);
        OIDCAttributeMapperHelper.addIncludeInTokensConfig(CONFIG, AssignmentsProtocolMapper.class);
        var fields = new ProviderConfigProperty(CLAIM_FIELDS, "Fields of the claim",
                "The fields that each entry has. orgUnitId is required. Every client that gets the token can read"
                        + " them, also the staff number and the employment status.",
                ProviderConfigProperty.MULTIVALUED_LIST_TYPE, null,
                AssignmentField.allKeys().toArray(String[]::new));
        fields.setRequired(true);
        CONFIG.add(fields);
        CONFIG.add(new ProviderConfigProperty(LIMIT_ORG_UNIT_IDS, "Limit to org units",
                "The IDs of org units. Only the assignments in these units and in the units below them in the default"
                        + " hierarchy are added. With no ID, all assignments are added.",
                ProviderConfigProperty.MULTIVALUED_STRING_TYPE, null));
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
        return "Adds the org unit assignments of the user that hold today. A setting names the fields, such as the job"
                + " title, the work location and the cost center that apply, or the path of the org unit.";
    }

    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return CONFIG;
    }

    @Override
    public void validateConfig(KeycloakSession session, RealmModel realm, ProtocolMapperContainerModel client,
            ProtocolMapperModel mapperModel) throws ProtocolMapperConfigException {
        super.validateConfig(session, realm, client, mapperModel);
        try {
            fieldsOf(mapperModel);
        } catch (IllegalArgumentException e) {
            throw new ProtocolMapperConfigException(e.getMessage(), "fuhito.claim.fields.invalid", e);
        }
        Set<OrgUnitId> limit;
        try {
            limit = limitOf(mapperModel);
        } catch (IllegalArgumentException e) {
            throw new ProtocolMapperConfigException("Each org unit of the limit must be the ID of an org unit.",
                    "fuhito.limit.orgUnitIds.invalid", e);
        }
        EntityManager em = session.getProvider(JpaConnectionProvider.class).getEntityManager();
        Set<OrgUnitId> missing = missingUnits(new JpaOrgUnitStore(em, new RealmId(realm.getId())), limit);
        if (!missing.isEmpty()) {
            throw new ProtocolMapperConfigException("The realm has no org unit with the ID " + joinIds(missing) + ".",
                    "fuhito.limit.orgUnitIds.not_found");
        }
    }

    @Override
    List<Map<String, Object>> readEntries(KeycloakSession own, UserSessionModel userSession, Locale language,
            ProtocolMapperModel mapper) {
        Set<AssignmentField> fields = fieldsOf(mapper);
        Set<OrgUnitId> limit = limitOf(mapper);
        EntityManager em = own.getProvider(JpaConnectionProvider.class).getEntityManager();
        RealmId realmId = new RealmId(userSession.getRealm().getId());
        var orgUnits = new JpaOrgUnitStore(em, realmId);
        Set<OrgUnitId> missing = missingUnits(orgUnits, limit);
        if (!missing.isEmpty()) {
            LOG.warnf("The mapper %s of the realm %s is limited to org units that do not exist. Their IDs are %s.",
                    mapper.getName(), userSession.getRealm().getName(), joinIds(missing));
        }
        MembershipService membership = new MembershipService(new JpaAssignmentStore(em, realmId),
                new JpaPeriodOfServiceStore(em, realmId), orgUnits, new JpaRefItemStore(em, realmId), userId -> true,
                new UnitDays(orgUnits, RealmTime.ruleOrUtc(userSession.getRealm()), Clock.systemUTC()));
        // The provider of organizations reads the realm from the context, and a session of its own starts with none.
        own.getContext().setRealm(own.realms().getRealm(realmId.value()));
        var organizations = new KeycloakOrganizations(own);
        return membership.assignmentsOf(new UserId(userSession.getUser().getId()), null, true).stream()
                .map(member -> new EntrySource(member, language, organizations))
                .filter(source -> limit.isEmpty()
                        || source.unitsUpward().anyMatch(unit -> limit.contains(unit.id())))
                .map(source -> source.entryWith(fields))
                .toList();
    }

    private static Set<AssignmentField> fieldsOf(ProtocolMapperModel mapper) {
        Set<AssignmentField> fields = EnumSet.noneOf(AssignmentField.class);
        for (String key : listOf(mapper, CLAIM_FIELDS)) {
            fields.add(AssignmentField.withKey(key).orElseThrow(() -> new IllegalArgumentException(
                    "The claim has no field \"" + key + "\". Its fields are "
                            + String.join(", ", AssignmentField.allKeys()) + ".")));
        }
        if (!fields.contains(AssignmentField.ORG_UNIT_ID)) {
            throw new IllegalArgumentException("The fields of the claim must have orgUnitId.");
        }
        return fields;
    }

    // An empty item is an error and not skipped, because a limit must never turn into no limit. Keycloak leaves a
    // setting with an empty text out.
    private static Set<OrgUnitId> limitOf(ProtocolMapperModel mapper) {
        return listOf(mapper, LIMIT_ORG_UNIT_IDS).stream().map(OrgUnitId::new)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static List<String> listOf(ProtocolMapperModel mapper, String key) {
        String items = settingOf(mapper, key);
        return items == null ? List.of() : List.of(Constants.CFG_DELIMITER_PATTERN.split(items, -1));
    }

    private static Set<OrgUnitId> missingUnits(OrgUnitStore orgUnits, Set<OrgUnitId> limit) {
        Set<OrgUnitId> missing = new LinkedHashSet<>(limit);
        if (!limit.isEmpty()) {
            orgUnits.findUnits(limit).forEach(unit -> missing.remove(unit.id()));
        }
        return missing;
    }

    private static String joinIds(Set<OrgUnitId> ids) {
        return ids.stream().map(OrgUnitId::value).collect(Collectors.joining(", "));
    }
}
