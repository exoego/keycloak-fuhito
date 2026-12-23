package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.store.ResourceRemoval;
import net.exoego.keycloak.fuhito.store.ResourceRemoval.RemovableResource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RemovalServiceTest {

    private static final String UNUSED = "00000000-0000-4000-8000-000000000001";
    private static final String USED = "00000000-0000-4000-8000-000000000002";

    private final List<String> removed = new ArrayList<>();
    private final RemovalService service = new RemovalService(new ResourceRemoval() {
        @Override
        public boolean resourceExists(RemovableResource kind, String id) {
            return !id.equals("nope");
        }

        @Override
        public List<String> dependentsOf(RemovableResource kind, String id) {
            return id.equals(USED) ? List.of("assignments", "children") : List.of();
        }

        @Override
        public void removeResource(RemovableResource kind, String id) {
            removed.add(kind + " " + id);
        }
    }, OrgUnitAccess.ANY);

    @Test
    void removesWhatNothingRefersTo() {
        service.removeResource(RemovableResource.ASSIGNMENT, UNUSED);

        assertEquals(List.of("ASSIGNMENT " + UNUSED), removed);
        FuhitoException used = assertThrows(FuhitoException.class,
                () -> service.removeResource(RemovableResource.ORG_UNIT, USED));
        assertEquals("org_unit.in_use", used.errorCode());
        assertEquals(Map.of("id", USED, "uses", "assignments, children"), used.messageParams());
        assertEquals("period_of_service.not_found", assertThrows(FuhitoException.class,
                () -> service.removeResource(RemovableResource.PERIOD_OF_SERVICE, "nope")).errorCode());
        assertEquals(List.of("ASSIGNMENT " + UNUSED), removed);
    }
}
