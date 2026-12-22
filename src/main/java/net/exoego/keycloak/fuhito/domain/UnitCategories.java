package net.exoego.keycloak.fuhito.domain;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The categories of org units that a search keeps.
 *
 * @param kept the categories, one at least
 */
@Schema(hidden = true)
public record UnitCategories(Set<UnitCategory> kept) {

    /**
     * Takes the categories.
     *
     * @param kept the categories
     * @throws IllegalArgumentException when there is none
     */
    public UnitCategories {
        if (kept.isEmpty()) {
            throw new IllegalArgumentException("A search keeps one category at least");
        }
        kept = Set.copyOf(kept);
    }

    /**
     * Reads the text of a query, which JAX-RS gives after the check of its form.
     *
     * @param text the names of the categories with a comma between them
     * @throws FuhitoException when a name is no category or is there twice
     */
    public UnitCategories(String text) {
        this(namedIn("unitCategory", text));
    }

    /**
     * Makes the categories from the text that a field of a request gives.
     *
     * @param field the name of the field, for the error
     * @param text the names of the categories with a comma between them
     * @return the categories
     * @throws FuhitoException when a name is no category or is there twice
     */
    public static UnitCategories ofField(String field, String text) {
        return new UnitCategories(namedIn(field, text));
    }

    /**
     * Gives the search for some categories.
     *
     * @param first a category
     * @param more more categories
     * @return the categories
     */
    public static UnitCategories keepOnly(UnitCategory first, UnitCategory... more) {
        return new UnitCategories(EnumSet.of(first, more));
    }

    /**
     * Gives the search for every category but one.
     *
     * @param left the category to leave out
     * @return the categories
     */
    public static UnitCategories allExcept(UnitCategory left) {
        return new UnitCategories(EnumSet.complementOf(EnumSet.of(left)));
    }

    private static Set<UnitCategory> namedIn(String field, String text) {
        Set<UnitCategory> kept = EnumSet.noneOf(UnitCategory.class);
        Arrays.stream(text.split(",", -1)).forEach(name -> {
            if (!kept.add(Checks.optionalEnum(field, UnitCategory.class, name, null))) {
                throw FuhitoException.invalidValue("invalid.choice_twice", Map.of("field", field, "value", name));
            }
        });
        return kept;
    }
}
