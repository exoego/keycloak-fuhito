package net.exoego.keycloak.fuhito.jpa;

import java.util.Collection;

import com.google.errorprone.annotations.CompileTimeConstant;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;

/**
 * A condition on many IDs that binds them as one array.
 * A list after {@code in} binds one value for each ID, and PostgreSQL takes at most 65,535 values in a statement.
 */
final class ManyIds {

    private ManyIds() {
    }

    /**
     * The condition in HQL that a path is one of the IDs of a parameter.
     * The function {@code array_contains} of Hibernate becomes the operator {@code @>}, which no plain index
     * serves. So the condition is written as SQL.
     *
     * @param path the path of the ID
     * @param parameter the name of the parameter, which takes the value of {@link #arrayOf}
     * @return the condition
     */
    static QueryText isOneOf(@CompileTimeConstant final String path, @CompileTimeConstant final String parameter) {
        return isOneOf(QueryText.ofConstant(path), parameter);
    }

    static QueryText isOneOf(QueryText path, @CompileTimeConstant final String parameter) {
        return QueryText.ofTemplate("cast(sql('? = any(?)', %s, :%s) as boolean)", path,
                QueryText.ofConstant(parameter));
    }

    /**
     * A derived table in HQL with one row for each ID of a parameter, in the column {@code id}.
     * The function {@code unnest} of Hibernate needs the type of the array before the parameter is bound, so the
     * table is written as SQL.
     *
     * @param parameter the name of the parameter, which takes the value of {@link #arrayOf}
     * @return the derived table, to put after {@code from} with an alias
     */
    static QueryText derivedTable(@CompileTimeConstant final String parameter) {
        return QueryText.ofTemplate("(select cast(sql('unnest(?)', :%s) as String) as id)",
                QueryText.ofConstant(parameter));
    }

    /**
     * The value to bind.
     *
     * @param ids the IDs
     * @return the IDs as an array
     */
    static String[] arrayOf(Collection<String> ids) {
        return ids.toArray(String[]::new);
    }

    /**
     * The value to bind for IDs of a type.
     *
     * @param ids the IDs
     * @return their texts as an array
     */
    static String[] textsOf(Collection<? extends ExtensionId> ids) {
        return ids.stream().map(ExtensionId::value).toArray(String[]::new);
    }

    /**
     * The value to bind for Keycloak IDs of a type.
     *
     * @param ids the IDs
     * @return their texts as an array
     */
    static String[] textsOfKeycloakIds(Collection<? extends KeycloakId> ids) {
        return ids.stream().map(KeycloakId::value).toArray(String[]::new);
    }
}
