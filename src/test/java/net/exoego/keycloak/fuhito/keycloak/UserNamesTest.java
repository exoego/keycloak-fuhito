package net.exoego.keycloak.fuhito.keycloak;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserNamesTest {

    // A model that answers the getters of some values and null for any other.
    private static <T> T modelWith(Class<T> type, Map<String, String> values) {
        return type.cast(Proxy.newProxyInstance(UserNamesTest.class.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> values.get(args == null ? method.getName() : (String) args[0])));
    }

    @Test
    void theGivenNameComesFirstUnlessTheRealmSaysOtherwise() {
        assertEquals("Taro Yamada", UserNames.fullName("Taro", "Yamada", null));
        assertEquals("Taro Yamada", UserNames.fullName("Taro", "Yamada", "given-first"));
        assertEquals("Taro Yamada", UserNames.fullName("Taro", "Yamada", "something else"));
        assertEquals("山田 太郎", UserNames.fullName("太郎", "山田", "family-first"));
    }

    // A change from no value to given-first or to any other text changes no read.
    @Test
    void onlyFamilyFirstPutsTheFamilyNameFirst() {
        assertEquals(List.of("山田 太郎", "太郎 山田", "太郎 山田", "太郎 山田", "太郎 山田"),
                Stream.of("family-first", "given-first", null, "", "Family-First")
                        .map(order -> UserNames.fullName("太郎", "山田", order)).toList());
    }

    @Test
    void aMissingPartIsLeftOut() {
        assertEquals("Taro", UserNames.fullName(" Taro ", null, null));
        assertEquals("山田", UserNames.fullName("  ", "山田", "family-first"));
        assertEquals("", UserNames.fullName(null, null, null));
    }

    @Test
    void theNameOfAUserTakesTheOrderOfItsRealm() {
        RealmModel realm = modelWith(RealmModel.class, Map.of(UserNames.ORDER_ATTRIBUTE, "family-first"));

        assertEquals("山田 太郎", UserNames.fullName(realm,
                modelWith(UserModel.class, Map.of("getFirstName", "太郎", "getLastName", "山田"))));
        assertEquals("", UserNames.fullName(realm, null));
    }
}
