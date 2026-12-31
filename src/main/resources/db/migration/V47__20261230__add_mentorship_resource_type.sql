-- ResourceType.MENTORSHIP (id 9) is written by PostgresResourceRepository but was never seeded,
-- so every mentorship upload violated the resource.resource_type_id foreign key.
INSERT INTO resource_type (id, name, description) VALUES
(9, 'MENTORSHIP', 'Mentorship resource')
ON CONFLICT (id) DO NOTHING;
