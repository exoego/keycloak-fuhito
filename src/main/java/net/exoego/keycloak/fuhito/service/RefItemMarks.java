package net.exoego.keycloak.fuhito.service;

import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindCode;

/**
 * The rules of the marks of a reference item, which a write and a restore both check.
 */
final class RefItemMarks {

    private RefItemMarks() {
    }

    /**
     * Requires marks that the kind of an item can have. Only a unit type has {@code unitCategory}, and only an
     * assignment kind has {@code actingHead}.
     *
     * @param kind the kind of the item
     * @param marks the marks
     * @throws FuhitoException when the kind cannot have a mark
     */
    static void requireAllowed(RefKindCode kind, RefItemService.Marks marks) {
        requireKind(kind, RefKind.UNIT_TYPE, marks.unitCategory() != null, "ref_item.unit_category_kind");
        requireKind(kind, RefKind.ASSIGNMENT_KIND, Boolean.TRUE.equals(marks.actingHead()),
                "ref_item.acting_head_kind");
    }

    private static void requireKind(RefKindCode kind, RefKind allowed, boolean marked, String error) {
        if (marked && !kind.isCodeOf(allowed)) {
            throw FuhitoException.invalidValue(error, Map.of("kind", kind));
        }
    }
}
