package net.exoego.keycloak.fuhito.keycloak;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Unchecked;
import org.jboss.logging.Logger;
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
 * Adds a list of entries about the user to tokens. A list over the limit of the mapper, or one that cannot be read, is
 * left out as a whole, and the login goes on.
 */
abstract class EntryListMapper extends AbstractOIDCProtocolMapper
        implements OIDCAccessTokenMapper, OIDCIDTokenMapper, UserInfoTokenMapper {

    /**
     * The setting with the most bytes that the claim has in an access token or an ID token.
     */
    static final String MAX_BYTES = "fuhito.max.bytes";

    /**
     * The most bytes of the claim when the mapper has no setting for it.
     * Servers that take 8 KiB of headers by default then still take the token.
     */
    static final int DEFAULT_MAX_BYTES = 4096;

    private static final Logger LOG = Logger.getLogger(EntryListMapper.class);

    private final String defaultClaim;
    private final String entriesText;

    /**
     * Creates the mapper.
     *
     * @param defaultClaim the claim name when the mapper has none
     * @param entriesText what the entries are, for the log
     */
    EntryListMapper(String defaultClaim, String entriesText) {
        this.defaultClaim = defaultClaim;
        this.entriesText = entriesText;
    }

    /**
     * Reads the entries.
     *
     * @param own a session of its own
     * @param userSession the session of the user
     * @param language the language of the names
     * @param mapper the settings of the mapper
     * @return the entries
     */
    abstract List<Map<String, Object>> readEntries(KeycloakSession own, UserSessionModel userSession, Locale language,
            ProtocolMapperModel mapper);

    /**
     * Describes the setting of the limit for the admin console.
     *
     * @return the setting
     */
    static ProviderConfigProperty limitSetting() {
        return new ProviderConfigProperty(MAX_BYTES, "Maximum size of the claim",
                "The most bytes that the claim may have as JSON. An access token or an ID token gets no claim when it"
                        + " would be larger. The user info response has no limit.",
                ProviderConfigProperty.INTEGER_TYPE, String.valueOf(DEFAULT_MAX_BYTES));
    }

    /**
     * Returns a setting of a mapper. A mapper that comes with no settings at all has none.
     *
     * @param mapper the mapper
     * @param key the key of the setting
     * @return the text, or null when the mapper has no such setting
     */
    static String settingOf(ProtocolMapperModel mapper, String key) {
        return mapper.getConfig() == null ? null : mapper.getConfig().get(key);
    }

    @Override
    public String getDisplayCategory() {
        return TOKEN_MAPPER_CATEGORY;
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

    private void setClaim(IDToken token, ProtocolMapperModel mappingModel, UserSessionModel userSession,
            KeycloakSession session, int maxBytes) {
        String name = claimName(mappingModel);
        Locale locale = session.getContext().resolveLocale(userSession.getUser());
        try {
            // An error of the database rolls its transaction back. In the one of the login, the client would get a
            // token whose session is not stored.
            var claim = KeycloakModelUtils.runJobInTransactionWithResult(session.getKeycloakSessionFactory(),
                    own -> readEntries(own, userSession, locale, mappingModel));
            int bytes = Unchecked.runIo(() -> JsonSerialization.writeValueAsBytes(claim)).length;
            if (bytes > maxBytes) {
                LOG.warnf("A token of the user with the ID %s has no claim %s, because it would have %d bytes and the"
                        + " mapper allows %d.", userSession.getUser().getId(), name, bytes, maxBytes);
                return;
            }
            token.getOtherClaims().put(name, claim);
        } catch (RuntimeException e) {
            LOG.errorf(e, "A token of the user with the ID %s has no claim %s, because the read of the %s"
                    + " failed.", userSession.getUser().getId(), name, entriesText);
        }
    }

    private String claimName(ProtocolMapperModel mapper) {
        String claim = mapper.getConfig().get(OIDCAttributeMapperHelper.TOKEN_CLAIM_NAME);
        return claim == null || claim.isBlank() ? defaultClaim : claim;
    }

    private static int maxBytes(ProtocolMapperModel mapper) throws ProtocolMapperConfigException {
        String bytes = settingOf(mapper, MAX_BYTES);
        if (bytes == null || bytes.isBlank()) {
            return DEFAULT_MAX_BYTES;
        }
        if (!bytes.matches("[1-9][0-9]{0,8}")) {
            throw new ProtocolMapperConfigException("The maximum size of the claim must be a whole number of bytes from"
                    + " 1 to 999999999.", "fuhito.max.bytes.invalid");
        }
        return Integer.parseInt(bytes);
    }
}
