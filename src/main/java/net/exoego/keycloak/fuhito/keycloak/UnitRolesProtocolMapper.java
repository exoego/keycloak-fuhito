package net.exoego.keycloak.fuhito.keycloak;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.JpaOrgUnitStore;
import net.exoego.keycloak.fuhito.jpa.JpaPeriodOfServiceStore;
import net.exoego.keycloak.fuhito.jpa.JpaPersonStore;
import net.exoego.keycloak.fuhito.jpa.JpaRefItemStore;
import net.exoego.keycloak.fuhito.jpa.JpaUnitRoleStore;
import net.exoego.keycloak.fuhito.service.OrgUnitAccess;
import net.exoego.keycloak.fuhito.service.UnitDays;
import net.exoego.keycloak.fuhito.service.UnitRoleService;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.ProtocolMapperModel;
import org.keycloak.models.UserSessionModel;
import org.keycloak.protocol.oidc.mappers.OIDCAttributeMapperHelper;
import org.keycloak.provider.ProviderConfigProperty;

/**
 * Adds the roles over org units of the user that hold today to tokens.
 */
public class UnitRolesProtocolMapper extends EntryListMapper {

    /**
     * The provider ID.
     */
    public static final String ID = "fuhito-unit-roles-mapper";

    /**
     * The claim name when the mapper has none.
     */
    public static final String DEFAULT_CLAIM = "unitRoles";

    private static final List<ProviderConfigProperty> CONFIG = new ArrayList<>();

    static {
        OIDCAttributeMapperHelper.addTokenClaimNameConfig(CONFIG);
        OIDCAttributeMapperHelper.addIncludeInTokensConfig(CONFIG, UnitRolesProtocolMapper.class);
        CONFIG.add(limitSetting());
    }

    /**
     * Creates the mapper.
     */
    public UnitRolesProtocolMapper() {
        super(DEFAULT_CLAIM, "roles over org units");
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayType() {
        return "Org unit roles";
    }

    @Override
    public String getHelpText() {
        return "Adds the roles that the user holds over org units today, such as the HR contact of a division, each"
                + " with its org unit and whether it covers the units below too.";
    }

    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return CONFIG;
    }

    @Override
    List<Map<String, Object>> readEntries(KeycloakSession own, UserSessionModel userSession, Locale language,
            ProtocolMapperModel mapper) {
        EntityManager em = own.getProvider(JpaConnectionProvider.class).getEntityManager();
        RealmId realmId = new RealmId(userSession.getRealm().getId());
        var orgUnits = new JpaOrgUnitStore(em, realmId);
        UnitRoleService unitRoles = new UnitRoleService(new JpaUnitRoleStore(em, realmId),
                new UnitRoleService.Sources(new JpaPeriodOfServiceStore(em, realmId), orgUnits,
                        new JpaRefItemStore(em, realmId)),
                new UnitDays(orgUnits, RealmTime.ruleOrUtc(userSession.getRealm()), Clock.systemUTC()),
                OrgUnitAccess.ANY);
        return new JpaPersonStore(em, realmId).findByUser(new UserId(userSession.getUser().getId())).stream()
                .flatMap(person -> unitRoles.allOfPerson(person.id()).stream())
                .map(holder -> claimEntry(holder, language))
                .toList();
    }

    private static Map<String, Object> claimEntry(UnitRoleService.Holder holder, Locale language) {
        UnitRole role = holder.view().role();
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("role", RefItemCode.textOf(holder.view().code()));
        entry.put("orgUnitId", role.orgUnitId().value());
        entry.put("orgUnitName", holder.orgUnitNames().valueIn(language).name());
        entry.put("includesDescendants", role.includesDescendants());
        return entry;
    }
}
