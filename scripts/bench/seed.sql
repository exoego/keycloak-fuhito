-- Fills one realm with a large organization. psql sets :realm to the ID of the realm, :units to the number of
-- org units below the company, and :people to the number of people.
-- 1 company, 50 divisions, 500 departments, and teams for the rest. One move for 30% of the people.
-- The realm has its default hierarchy from its start. Every name is in English, the primary language.

-- The ID of a resource is the text of a UUID. This makes the same one from the same name in each run.
CREATE FUNCTION bench_id(name text) RETURNS text IMMUTABLE LANGUAGE sql AS 'SELECT md5(name)::uuid::text';

INSERT INTO fuhito_change_log_counter (realm_id, last_sequence) VALUES (:'realm', :people * 4);
INSERT INTO fuhito_ref_item (id, realm_id, kind, code, display_order, attributes, active, unit_category) VALUES
  (bench_id('bench-company'), :'realm', 'UNIT_TYPE', 'company', 0, '{}', true, 'LEGAL_ENTITY'),
  (bench_id('bench-unit'), :'realm', 'UNIT_TYPE', 'unit', 0, '{}', true, 'ORDINARY_UNIT'),
  (bench_id('bench-nurse'), :'realm', 'OCCUPATION', 'nurse', 0, '{}', true, null),
  (bench_id('bench-full'), :'realm', 'EMPLOYMENT_TYPE', 'full-time', 0, '{}', true, null);
-- The names of each item hold for every date.
INSERT INTO fuhito_ref_item_name (period_id, language, realm_id, ref_item_id, valid_from, valid_to, is_primary, name) VALUES
  (bench_id('bench-company'), 'en', :'realm', bench_id('bench-company'), NULL, NULL, true, 'Company'),
  (bench_id('bench-unit'), 'en', :'realm', bench_id('bench-unit'), NULL, NULL, true, 'Unit'),
  (bench_id('bench-nurse'), 'en', :'realm', bench_id('bench-nurse'), NULL, NULL, true, 'Nurse'),
  (bench_id('bench-full'), 'en', :'realm', bench_id('bench-full'), NULL, NULL, true, 'Full time');

-- n = 0 is the company. 1 to 50 are divisions, 51 to 550 departments, and the rest are teams.
CREATE TEMP TABLE bench_unit AS
SELECT n, bench_id('u-' || n) AS id,
       CASE WHEN n = 0 THEN NULL
            WHEN n <= 50 THEN bench_id('u-0')
            WHEN n <= 550 THEN bench_id('u-' || (1 + (n - 51) / 10))
            ELSE bench_id('u-' || (51 + (n - 551) % 500)) END AS parent
FROM generate_series(0, :units) n;

INSERT INTO fuhito_org_unit (id, realm_id) SELECT id, :'realm' FROM bench_unit;
-- One unit in five got a new name in 2023, so it has two versions.
INSERT INTO fuhito_org_unit_version (id, realm_id, org_unit_id, valid_from, valid_to, code, unit_type_id, display_order, attributes)
SELECT bench_id('v1-' || n), :'realm', id, DATE '2020-04-01', CASE WHEN n % 5 = 1 THEN DATE '2023-04-01' END,
       'c' || n, CASE WHEN n = 0 THEN bench_id('bench-company') ELSE bench_id('bench-unit') END, n % 7, '{}'
FROM bench_unit;
INSERT INTO fuhito_org_unit_version (id, realm_id, org_unit_id, valid_from, valid_to, code, unit_type_id, display_order, attributes)
SELECT bench_id('v2-' || n), :'realm', id, DATE '2023-04-01', NULL, 'c' || n, bench_id('bench-unit'), n % 7, '{}'
FROM bench_unit WHERE n % 5 = 1;
INSERT INTO fuhito_org_unit_version_name (version_id, language, realm_id, is_primary, name, phonetic_name)
SELECT bench_id('v1-' || n), 'en', :'realm', true, 'Unit ' || n, 'unit ' || lpad(n::text, 5, '0') FROM bench_unit;
INSERT INTO fuhito_org_unit_version_name (version_id, language, realm_id, is_primary, name, phonetic_name)
SELECT bench_id('v2-' || n), 'en', :'realm', true, 'New unit ' || n, 'unit ' || lpad(n::text, 5, '0')
FROM bench_unit WHERE n % 5 = 1;
INSERT INTO fuhito_org_unit_link (id, realm_id, hierarchy_id, child_id, parent_id, valid_from, valid_to)
SELECT bench_id('l-' || n), :'realm', h.id, u.id, u.parent, DATE '2020-04-01', NULL
FROM bench_unit u JOIN fuhito_hierarchy h ON h.realm_id = :'realm' AND h.code = 'default' WHERE u.parent IS NOT NULL;

-- The company is at site 0 with cost center 0. Each division has a cost center, and one division in five a site of
-- its own. One team in ten is at site 3.
INSERT INTO fuhito_ref_item (id, realm_id, kind, code, display_order, attributes, active, unit_category)
SELECT bench_id('bench-wl-' || n), :'realm', 'WORK_LOCATION', 'site-' || n, 0, '{}', true, null
FROM generate_series(0, 10) n;
INSERT INTO fuhito_ref_item_name (period_id, language, realm_id, ref_item_id, valid_from, valid_to, is_primary, name)
SELECT bench_id('bench-wl-' || n), 'en', :'realm', bench_id('bench-wl-' || n), NULL, NULL, true, 'Site ' || n
FROM generate_series(0, 10) n;
INSERT INTO fuhito_ref_item (id, realm_id, kind, code, display_order, attributes, active, unit_category)
VALUES (bench_id('bench-home'), :'realm', 'WORK_LOCATION', 'home', 0, '{}', true, null);
INSERT INTO fuhito_ref_item_name (period_id, language, realm_id, ref_item_id, valid_from, valid_to, is_primary, name)
VALUES (bench_id('bench-home'), 'en', :'realm', bench_id('bench-home'), NULL, NULL, true, 'Home');
INSERT INTO fuhito_ref_item (id, realm_id, kind, code, display_order, attributes, active, unit_category)
SELECT bench_id('bench-cc-' || n), :'realm', 'COST_CENTER', 'cc-' || n, 0, '{}', true, null
FROM generate_series(0, 50) n;
INSERT INTO fuhito_ref_item_name (period_id, language, realm_id, ref_item_id, valid_from, valid_to, is_primary, name)
SELECT bench_id('bench-cc-' || n), 'en', :'realm', bench_id('bench-cc-' || n), NULL, NULL, true, 'Cost center ' || n
FROM generate_series(0, 50) n;
UPDATE fuhito_org_unit_version v SET work_location_id = bench_id('bench-wl-0'), cost_center_id = bench_id('bench-cc-0') FROM bench_unit u
WHERE v.realm_id = :'realm' AND v.org_unit_id = u.id AND u.n = 0;
UPDATE fuhito_org_unit_version v SET cost_center_id = bench_id('bench-cc-' || u.n),
  work_location_id = CASE WHEN u.n % 5 = 0 THEN bench_id('bench-wl-' || (u.n / 5)) END
FROM bench_unit u WHERE v.realm_id = :'realm' AND v.org_unit_id = u.id AND u.n BETWEEN 1 AND 50;
UPDATE fuhito_org_unit_version v SET work_location_id = bench_id('bench-wl-3') FROM bench_unit u
WHERE v.realm_id = :'realm' AND v.org_unit_id = u.id AND u.n > 550 AND u.n % 10 = 3;

INSERT INTO fuhito_person (id, realm_id, attributes)
SELECT bench_id('p-' || n), :'realm', '{}' FROM generate_series(0, :people - 1) n;
INSERT INTO fuhito_person_name (period_id, language, realm_id, person_id, is_primary, name)
SELECT bench_id('pn-' || n), 'en', :'realm', bench_id('p-' || n), true, 'Person ' || n FROM generate_series(0, :people - 1) n;
INSERT INTO fuhito_employment (id, realm_id, person_id, employer_id, staff_number)
SELECT bench_id('m-' || n), :'realm', bench_id('p-' || n), bench_id('u-0'), 'S' || n FROM generate_series(0, :people - 1) n;
INSERT INTO fuhito_period_of_service (id, realm_id, employment_id, valid_from, person_id, employer_id)
SELECT bench_id('e-' || n), :'realm', bench_id('m-' || n), DATE '2020-04-01', bench_id('p-' || n), bench_id('u-0') FROM generate_series(0, :people - 1) n;
INSERT INTO fuhito_period_of_service_terms (id, realm_id, period_of_service_id, valid_from, employment_type_id, status, work_percent, attributes)
SELECT bench_id('t-' || n), :'realm', bench_id('e-' || n), DATE '2020-04-01', bench_id('bench-full'), 'ACTIVE', 100, '{}' FROM generate_series(0, :people - 1) n;

-- Person n works in unit n % (units + 1) today. The first people are the heads of their units.
-- Three in ten were in another unit until 2024.
-- The version of each assignment comes before its rows, which refer to it.
INSERT INTO fuhito_assignment_version (id, realm_id, version)
SELECT bench_id('a-' || n), :'realm', 1 FROM generate_series(0, :people - 1) n
UNION ALL
SELECT bench_id('b-' || n), :'realm', 1 FROM generate_series(0, :people - 1) n WHERE n % 10 < 3;
INSERT INTO fuhito_assignment (id, realm_id, assignment_id, period_of_service_id, org_unit_id, valid_from, valid_to, occupation_id, is_head, is_primary, display_order, attributes)
SELECT bench_id('a-' || n), :'realm', bench_id('a-' || n), bench_id('e-' || n), bench_id('u-' || (n % (:units + 1))),
       CASE WHEN n % 10 < 3 THEN DATE '2024-04-01' ELSE DATE '2020-04-01' END, NULL,
       bench_id('bench-nurse'), n <= :units, true, n % 20, '{}'
FROM generate_series(0, :people - 1) n;
INSERT INTO fuhito_assignment (id, realm_id, assignment_id, period_of_service_id, org_unit_id, valid_from, valid_to, occupation_id, is_head, is_primary, display_order, attributes)
SELECT bench_id('b-' || n), :'realm', bench_id('b-' || n), bench_id('e-' || n), bench_id('u-' || ((n * 7) % (:units + 1))), DATE '2020-04-01', DATE '2024-04-01',
       bench_id('bench-nurse'), false, true, 0, '{}'
FROM generate_series(0, :people - 1) n WHERE n % 10 < 3;
-- One person in ten works from home.
UPDATE fuhito_assignment SET work_location_id = bench_id('bench-home') WHERE realm_id = :'realm' AND id IN (SELECT bench_id('a-' || n) FROM generate_series(7, :people - 1, 10) n);

INSERT INTO fuhito_change_log (id, realm_id, recorded_at, resource_type, resource_id, operation, resource_path, sequence_number)
SELECT bench_id('c-' || n), :'realm', TIMESTAMP '2020-04-01' + n * INTERVAL '10 minutes', 'FUHITO_ASSIGNMENT', bench_id('a-' || (n % :people)),
       'UPDATE', 'fuhito/assignments/' || bench_id('a-' || (n % :people)), n
FROM generate_series(1, :people * 4) n;

ANALYZE;
