package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.hierarchyId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HierarchyServiceTest {

    private final MemoryHierarchyStore store = new MemoryHierarchyStore();
    private final HierarchyService service = new HierarchyService(store, OrgUnitAccess.ANY);

    private static FuhitoException rejectionOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run);
    }

    @Test
    void aRealmAlwaysHasTheDefaultHierarchy() {
        List<Hierarchy> hierarchies = service.listHierarchies(Page.ofRequest(null, null));

        assertEquals(List.of("default"), hierarchies.stream().map(hierarchy -> hierarchy.code().value()).toList());
        assertTrue(hierarchies.getFirst().isDefault());
        assertEquals(hierarchies, service.listHierarchies(Page.ofRequest(null, null)));
    }

    @Test
    void createsRenamesAndDeletesAHierarchy() {
        Hierarchy matrix = service.createHierarchy(TestIds.hierarchyCode("matrix"), "Matrix");

        assertFalse(matrix.isDefault());
        assertEquals(matrix, service.getHierarchy(matrix.id()));
        assertEquals(List.of("default", "matrix"),
                service.listHierarchies(Page.ofRequest(null,
                null)).stream().map(hierarchy -> hierarchy.code().value()).toList());
        assertEquals(List.of("matrix"),
                service.listHierarchies(Page.ofRequest(1,
                1)).stream().map(hierarchy -> hierarchy.code().value()).toList());

        Hierarchy renamed = service.renameHierarchy(matrix.id(), "Projects");
        assertEquals(new Hierarchy(matrix.id(), TestIds.hierarchyCode("matrix"), "Projects", 1), renamed);
        assertEquals(renamed, service.getHierarchy(matrix.id()));

        service.deleteHierarchy(matrix.id());
        assertEquals("hierarchy.not_found", rejectionOf(() -> service.getHierarchy(matrix.id())).errorCode());
    }

    @Test
    void rejectsBadValuesAndATakenCode() {
        service.createHierarchy(TestIds.hierarchyCode("matrix"), "Matrix");

        FuhitoException taken = rejectionOf(() -> service.createHierarchy(TestIds.hierarchyCode("matrix"), "Again"));
        assertEquals(FuhitoException.Reason.CONFLICT, taken.failureReason());
        assertEquals("hierarchy.code_taken", taken.errorCode());
        assertEquals("hierarchy.code_taken",
                rejectionOf(() -> service.createHierarchy(TestIds.hierarchyCode("default"), "Mine")).errorCode());
        assertEquals(FuhitoException.Reason.INVALID,
                rejectionOf(() -> service.createHierarchy(TestIds.hierarchyCode("ok"), " ")).failureReason());
        HierarchyId id = service.listHierarchies(Page.ofRequest(1, 1)).getFirst().id();
        assertEquals(FuhitoException.Reason.INVALID,
                rejectionOf(() -> service.renameHierarchy(id, null)).failureReason());
        assertEquals(FuhitoException.Reason.NOT_FOUND,
                rejectionOf(() -> service.renameHierarchy(hierarchyId("nope"), "x")).failureReason());
        assertEquals("invalid.surrounding_space",
                rejectionOf(() -> service.createHierarchy(TestIds.hierarchyCode("ok"), " Projects")).errorCode());
        assertEquals("invalid.surrounding_space",
                rejectionOf(() -> service.renameHierarchy(id, "Projects\n")).errorCode());
        assertEquals("Matrix", service.getHierarchy(id).name());
    }

    @Test
    void theDefaultHierarchyAndAHierarchyWithLinksCannotBeDeleted() {
        HierarchyId defaultId = service.listHierarchies(Page.ofRequest(null, null)).getFirst().id();
        Hierarchy matrix = service.createHierarchy(TestIds.hierarchyCode("matrix"), "Matrix");
        store.withLinks.add(matrix.id());

        assertEquals("hierarchy.default", rejectionOf(() -> service.deleteHierarchy(defaultId)).errorCode());
        FuhitoException inUse = rejectionOf(() -> service.deleteHierarchy(matrix.id()));
        assertEquals(FuhitoException.Reason.CONFLICT, inUse.failureReason());
        assertEquals("hierarchy.in_use", inUse.errorCode());
        assertEquals("hierarchy.not_found",
                rejectionOf(() -> service.deleteHierarchy(hierarchyId("nope"))).errorCode());
        assertEquals(matrix, service.getHierarchy(matrix.id()));
    }
}
