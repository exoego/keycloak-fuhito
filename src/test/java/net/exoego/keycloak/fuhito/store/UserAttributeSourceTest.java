package net.exoego.keycloak.fuhito.store;

import java.util.Map;

import net.exoego.keycloak.fuhito.store.UserAttributeSource.Settings;
import net.exoego.keycloak.fuhito.store.UserAttributeSource.SyncField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserAttributeSourceTest {

    @Test
    void theSettingsNameTheAttributeOfEveryField() {
        Settings settings = Settings.ofEachField(true, field -> "x-" + field.settingName(), null);

        assertEquals("x-manager", settings.attributeNames().get(SyncField.MANAGER));
        assertEquals("x-employeeNumber", settings.attributeNames().get(SyncField.EMPLOYEE_NUMBER));
        Map<SyncField, String> oneField = Map.of(SyncField.TITLE, "title");
        assertThrows(IllegalArgumentException.class, () -> new Settings(true, oneField, null));
    }
}
