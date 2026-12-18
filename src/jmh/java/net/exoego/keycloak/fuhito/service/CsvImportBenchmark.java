package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;

import net.exoego.keycloak.fuhito.store.LongWrite;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

/**
 * Loads CSV files through the import service, as the import endpoint does with a dry run.
 * The stores keep their rows in memory, so the numbers are the work of the extension without the database.
 */
public class CsvImportBenchmark {

    private static final int UNITS = 500;
    private static final int PEOPLE = 500;
    private static final LocalDate FIRST_DAY = LocalDate.parse("2026-04-01");
    private static final LocalDate NEXT_YEAR = LocalDate.parse("2027-04-01");
    private static final String UNIT_FILE = ImportFiles.orgUnitFile(UNITS, "2026");
    private static final String RENAMED_UNIT_FILE = ImportFiles.orgUnitFile(UNITS, "2027");
    private static final String PEOPLE_FILE = ImportFiles.peopleFile(PEOPLE);

    /**
     * A realm with nothing in it. An import writes to the stores, so each call gets new ones.
     */
    @State(Scope.Thread)
    public static class EmptyRealm {

        CsvImportService service;

        @Setup(Level.Invocation)
        public void setUp() {
            service = newService();
        }
    }

    /**
     * A realm with the units of the first file. An import writes to the stores, so each call gets new ones.
     */
    @State(Scope.Thread)
    public static class RealmWithUnits {

        CsvImportService service;

        @Setup(Level.Invocation)
        public void setUp() {
            service = newService();
            requireNoErrors(service.applyCsv("orgUnits", UNIT_FILE, FIRST_DAY, false, null));
        }
    }

    @Benchmark
    public CsvImportService.Result createOrgUnits(EmptyRealm realm) {
        return requireNoErrors(realm.service.applyCsv("orgUnits", UNIT_FILE, FIRST_DAY, true, null));
    }

    @Benchmark
    public CsvImportService.Result renameOrgUnits(RealmWithUnits realm) {
        return requireNoErrors(realm.service.applyCsv("orgUnits", RENAMED_UNIT_FILE, NEXT_YEAR, true, null));
    }

    @Benchmark
    public CsvImportService.Result createPeople(EmptyRealm realm) {
        return requireNoErrors(realm.service.applyCsv("people", PEOPLE_FILE, FIRST_DAY, true, null));
    }

    private static CsvImportService.Result requireNoErrors(CsvImportService.Result result) {
        if (!result.errors().isEmpty()) {
            throw new IllegalStateException("The file has errors: " + result.errors());
        }
        return result;
    }

    private static CsvImportService newService() {
        MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
        MemoryRefItemStore refItems = new MemoryRefItemStore();
        MemoryOrgUnitStore orgUnitStore = new MemoryOrgUnitStore();
        MemoryAssignmentStore assignmentStore = new MemoryAssignmentStore();
        MemoryPeriodOfServiceStore periodOfServiceStore = new MemoryPeriodOfServiceStore();
        MemoryPersonStore personStore = new MemoryPersonStore();
        MemoryAttributeDefinitionStore definitions = new MemoryAttributeDefinitionStore();
        UserDirectory users = new UserDirectory() {
            @Override
            public boolean userExists(String userId) {
                return false;
            }

            @Override
            public Optional<String> findIdByUsername(String username) {
                return Optional.empty();
            }
        };
        OrgUnitService orgUnits = new OrgUnitService(orgUnitStore, externalIds, assignmentStore, refItems,
                Clock.systemUTC());
        EmploymentService periodsOfService = new EmploymentService(periodOfServiceStore, externalIds,
                assignmentStore, refItems, personStore, new MemoryReportingLineStore(), new MemoryUnitRoleStore(),
                new AnyEmployer());
        AssignmentService assignments = new AssignmentService(assignmentStore, externalIds, periodOfServiceStore,
                orgUnitStore, refItems, new MemoryReportingLineStore());
        ImportService.People people = new ImportService.People(periodsOfService, periodOfServiceStore, assignments,
                assignmentStore, users, new PersonService(personStore, externalIds, users, id -> false));
        ImportService importService = new ImportService(new RefItemService(refItems), refItems, orgUnits,
                orgUnitStore, people,
                new ImportService.Setup(new RealmKindService(new MemoryRealmKindStore(), refItems, definitions),
                        new AttributeDefinitionService(definitions, new MemoryAttributeValueStore(), refItems),
                        new HierarchyService(new MemoryHierarchyStore())),
                new ImportService.Organizations(new OrganizationLinkService(orgUnitStore, id -> false),
                        id -> false, id -> { }),
                new ImportService.Records(null, null, null,
                        new ExternalIdService(externalIds, SourceAccess.ANY), null),
                LongWrite.NONE);
        return new CsvImportService(importService, refItems, orgUnits, people, definitions::listByTarget);
    }
}
