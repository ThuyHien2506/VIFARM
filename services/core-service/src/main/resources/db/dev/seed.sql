SELECT pg_advisory_xact_lock(741852963::bigint);

INSERT INTO farm (manager_id, name, location, timezone)
SELECT manager.user_id, 'ViFarm Dev Farm', 'Lam Dong, Vietnam', 'Asia/Ho_Chi_Minh'
FROM manager
JOIN app_user ON app_user.id = manager.user_id
WHERE app_user.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1
    FROM farm existing_farm
    WHERE existing_farm.manager_id = manager.user_id
      AND existing_farm.name = 'ViFarm Dev Farm'
  );

UPDATE farm SET latitude = 11.750000, longitude = 108.500000
WHERE name = 'ViFarm Dev Farm' AND latitude IS NULL AND longitude IS NULL
  AND manager_id IN (SELECT id FROM app_user WHERE username LIKE 'dev-manager-%');

INSERT INTO zone (farm_id, name, area)
SELECT farm.id, 'Dev Zone A', 100.00
FROM farm
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1
    FROM zone existing_zone
    WHERE existing_zone.farm_id = farm.id
      AND existing_zone.name = 'Dev Zone A'
  );

INSERT INTO crop_cycle (zone_id, cultivar, planting_date, current_stage)
SELECT zone.id, 'Tomato', CURRENT_DATE - 7, 'INITIAL'
FROM zone
JOIN farm ON farm.id = zone.farm_id
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
WHERE farm.name = 'ViFarm Dev Farm'
  AND zone.name = 'Dev Zone A'
  AND app_user.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1
    FROM crop_cycle existing_cycle
    WHERE existing_cycle.zone_id = zone.id
      AND existing_cycle.status = 'ACTIVE'
  )
ON CONFLICT DO NOTHING;

INSERT INTO data_source (farm_id, name, source_type)
SELECT farm.id, 'Dev Sensor Simulator', 'SIMULATOR'
FROM farm
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
ON CONFLICT (farm_id, name) DO NOTHING;

-- Reference soil parameters for the demo zone; VWC itself always comes from observations.
INSERT INTO zone_soil_layer
  (zone_id, depth_from_m, depth_to_m, field_capacity, wilting_point, parameter_source)
SELECT z.id, layer.depth_from_m, layer.depth_to_m, 0.15, 0.07,
       'Dinh 2023, Don Duong reference; simulated across root layers'
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
CROSS JOIN (VALUES (0.000::numeric, 0.200::numeric),
                   (0.200::numeric, 0.800::numeric)) AS layer(depth_from_m, depth_to_m)
WHERE f.name = 'ViFarm Dev Farm' AND z.name = 'Dev Zone A'
  AND u.username LIKE 'dev-manager-%'
  AND NOT EXISTS (SELECT 1 FROM zone_soil_layer existing WHERE existing.zone_id = z.id)
ON CONFLICT (zone_id, depth_from_m) DO NOTHING;

INSERT INTO sensor_channel
  (source_id, zone_id, channel_key, metric, unit, installation_depth_m, depth_from_m, depth_to_m)
SELECT ds.id, z.id, c.channel_key, 'soil_moisture', 'm3/m3',
       c.installation_depth_m, c.depth_from_m, c.depth_to_m
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
JOIN data_source ds ON ds.farm_id = f.id AND ds.name = 'Dev Sensor Simulator'
CROSS JOIN (VALUES
  ('soil-10cm', 0.100::numeric, 0.000::numeric, 0.200::numeric),
  ('soil-40cm', 0.400::numeric, 0.200::numeric, 0.800::numeric)
) AS c(channel_key, installation_depth_m, depth_from_m, depth_to_m)
WHERE f.name = 'ViFarm Dev Farm' AND z.name = 'Dev Zone A'
  AND u.username LIKE 'dev-manager-%'
ON CONFLICT (source_id, channel_key) DO NOTHING;

-- Shared simulator measurements are separate logical channels under one source.
INSERT INTO sensor_channel (source_id, zone_id, channel_key, metric, unit)
SELECT ds.id, z.id, lower(replace(z.name, ' ', '-')) || '-' || c.metric,
       c.metric, c.unit
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
JOIN data_source ds ON ds.farm_id = f.id AND ds.name = 'Dev Sensor Simulator'
CROSS JOIN (VALUES
  ('air_temperature', 'degC'),
  ('relative_humidity', 'percent'),
  ('rainfall_1h', 'mm'),
  ('wind_speed', 'km/h')
) AS c(metric, unit)
WHERE f.name = 'ViFarm Dev Farm'
  AND z.name = 'Dev Zone A'
  AND u.username LIKE 'dev-manager-%'
ON CONFLICT (source_id, channel_key) DO NOTHING;

-- Attach previously ingested demo observations to their logical channels.
UPDATE observation o SET sensor_channel_id = sc.id
FROM sensor_channel sc
JOIN zone z ON z.id = sc.zone_id
JOIN farm f ON f.id = z.farm_id
WHERE o.source_id = sc.source_id AND o.zone_id = sc.zone_id
  AND o.metric = sc.metric AND o.unit = sc.unit
  AND o.sensor_channel_id IS NULL
  AND sc.metric IN ('air_temperature', 'relative_humidity', 'rainfall_1h', 'wind_speed')
  AND f.name = 'ViFarm Dev Farm';

INSERT INTO damage_matrix_version (farm_id, version_no, status, effective_from, damage_rates)
SELECT farm.id, 1, 'ACTIVE', now(),
  '[
    {"hazardType":"HEAT_STRESS","growthStage":"INITIAL","impactIndex":0.50},
    {"hazardType":"HEAT_STRESS","growthStage":"DEVELOPMENT","impactIndex":0.70},
    {"hazardType":"HEAT_STRESS","growthStage":"MID_SEASON","impactIndex":0.90},
    {"hazardType":"HEAT_STRESS","growthStage":"LATE_SEASON","impactIndex":0.65},
    {"hazardType":"WATER_DEFICIT","growthStage":"INITIAL","impactIndex":0.50},
    {"hazardType":"WATER_DEFICIT","growthStage":"DEVELOPMENT","impactIndex":0.70},
    {"hazardType":"WATER_DEFICIT","growthStage":"MID_SEASON","impactIndex":0.90},
    {"hazardType":"WATER_DEFICIT","growthStage":"LATE_SEASON","impactIndex":0.65},
    {"hazardType":"LATE_BLIGHT","growthStage":"INITIAL","impactIndex":0.50},
    {"hazardType":"LATE_BLIGHT","growthStage":"DEVELOPMENT","impactIndex":0.70},
    {"hazardType":"LATE_BLIGHT","growthStage":"MID_SEASON","impactIndex":0.90},
    {"hazardType":"LATE_BLIGHT","growthStage":"LATE_SEASON","impactIndex":0.65},
    {"hazardType":"EARLY_BLIGHT","growthStage":"INITIAL","impactIndex":0.50},
    {"hazardType":"EARLY_BLIGHT","growthStage":"DEVELOPMENT","impactIndex":0.70},
    {"hazardType":"EARLY_BLIGHT","growthStage":"MID_SEASON","impactIndex":0.90},
    {"hazardType":"EARLY_BLIGHT","growthStage":"LATE_SEASON","impactIndex":0.65},
    {"hazardType":"LEAF_SPOT","growthStage":"INITIAL","impactIndex":0.50},
    {"hazardType":"LEAF_SPOT","growthStage":"DEVELOPMENT","impactIndex":0.70},
    {"hazardType":"LEAF_SPOT","growthStage":"MID_SEASON","impactIndex":0.90},
    {"hazardType":"LEAF_SPOT","growthStage":"LATE_SEASON","impactIndex":0.65},
    {"hazardType":"BACTERIAL_SPOT","growthStage":"INITIAL","impactIndex":0.50},
    {"hazardType":"BACTERIAL_SPOT","growthStage":"DEVELOPMENT","impactIndex":0.70},
    {"hazardType":"BACTERIAL_SPOT","growthStage":"MID_SEASON","impactIndex":0.90},
    {"hazardType":"BACTERIAL_SPOT","growthStage":"LATE_SEASON","impactIndex":0.65}
  ]'::jsonb
FROM farm
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1
    FROM damage_matrix_version dmv
    WHERE dmv.farm_id = farm.id
      AND dmv.status = 'ACTIVE'
  );

-- Additional demo zones and crop cycles for Overview & Risk pages
INSERT INTO zone (farm_id, name, area)
SELECT farm.id, z.name, z.area
FROM farm
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
CROSS JOIN (VALUES ('Khu B', 120.00::numeric), ('Khu C', 150.00::numeric)) AS z(name, area)
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1 FROM zone existing_zone WHERE existing_zone.farm_id = farm.id AND existing_zone.name = z.name
  );

INSERT INTO crop_cycle (zone_id, cultivar, planting_date, current_stage)
SELECT zone.id, 'Tomato',
  CASE WHEN zone.name = 'Khu B' THEN CURRENT_DATE - 21 ELSE CURRENT_DATE - 42 END,
  CASE WHEN zone.name = 'Khu B' THEN 'DEVELOPMENT' ELSE 'MID_SEASON' END
FROM zone
JOIN farm ON farm.id = zone.farm_id
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
WHERE farm.name = 'ViFarm Dev Farm'
  AND zone.name IN ('Khu B', 'Khu C')
  AND app_user.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1 FROM crop_cycle existing_cycle WHERE existing_cycle.zone_id = zone.id AND existing_cycle.status = 'ACTIVE'
  )
ON CONFLICT DO NOTHING;

-- Demo water source, equipment, and materials
-- Khu B intentionally has no deep channel, demonstrating incomplete root coverage.
INSERT INTO zone_soil_layer
  (zone_id, depth_from_m, depth_to_m, field_capacity, wilting_point, parameter_source)
SELECT z.id, layer.depth_from_m, layer.depth_to_m, 0.15, 0.07,
       'Dinh 2023, Don Duong reference; simulated across root layers'
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
CROSS JOIN (VALUES (0.000::numeric, 0.200::numeric),
                   (0.200::numeric, 0.800::numeric)) AS layer(depth_from_m, depth_to_m)
WHERE f.name = 'ViFarm Dev Farm' AND z.name = 'Khu B'
  AND u.username LIKE 'dev-manager-%'
  AND NOT EXISTS (SELECT 1 FROM zone_soil_layer existing WHERE existing.zone_id = z.id)
ON CONFLICT (zone_id, depth_from_m) DO NOTHING;

INSERT INTO sensor_channel
  (source_id, zone_id, channel_key, metric, unit, installation_depth_m, depth_from_m, depth_to_m)
SELECT ds.id, z.id, 'khu-b-soil-10cm', 'soil_moisture', 'm3/m3',
       0.100, 0.000, 0.200
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
JOIN data_source ds ON ds.farm_id = f.id AND ds.name = 'Dev Sensor Simulator'
WHERE f.name = 'ViFarm Dev Farm' AND z.name = 'Khu B'
  AND u.username LIKE 'dev-manager-%'
ON CONFLICT (source_id, channel_key) DO NOTHING;

-- Khu C has a developed root zone, so both sensors contribute to the demo result.
INSERT INTO zone_soil_layer
  (zone_id, depth_from_m, depth_to_m, field_capacity, wilting_point, parameter_source)
SELECT z.id, layer.depth_from_m, layer.depth_to_m, 0.15, 0.07,
       'Dinh 2023, Don Duong reference; simulated across root layers'
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
CROSS JOIN (VALUES (0.000::numeric, 0.200::numeric),
                   (0.200::numeric, 0.800::numeric)) AS layer(depth_from_m, depth_to_m)
WHERE f.name = 'ViFarm Dev Farm' AND z.name = 'Khu C'
  AND u.username LIKE 'dev-manager-%'
  AND NOT EXISTS (SELECT 1 FROM zone_soil_layer existing WHERE existing.zone_id = z.id)
ON CONFLICT (zone_id, depth_from_m) DO NOTHING;

INSERT INTO sensor_channel
  (source_id, zone_id, channel_key, metric, unit, installation_depth_m, depth_from_m, depth_to_m)
SELECT ds.id, z.id, c.channel_key, 'soil_moisture', 'm3/m3',
       c.installation_depth_m, c.depth_from_m, c.depth_to_m
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
JOIN data_source ds ON ds.farm_id = f.id AND ds.name = 'Dev Sensor Simulator'
CROSS JOIN (VALUES
  ('khu-c-soil-10cm', 0.100::numeric, 0.000::numeric, 0.200::numeric),
  ('khu-c-soil-40cm', 0.400::numeric, 0.200::numeric, 0.800::numeric)
) AS c(channel_key, installation_depth_m, depth_from_m, depth_to_m)
WHERE f.name = 'ViFarm Dev Farm' AND z.name = 'Khu C'
  AND u.username LIKE 'dev-manager-%'
ON CONFLICT (source_id, channel_key) DO NOTHING;

INSERT INTO sensor_channel (source_id, zone_id, channel_key, metric, unit)
SELECT ds.id, z.id, lower(replace(z.name, ' ', '-')) || '-' || c.metric,
       c.metric, c.unit
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
JOIN data_source ds ON ds.farm_id = f.id AND ds.name = 'Dev Sensor Simulator'
CROSS JOIN (VALUES
  ('air_temperature', 'degC'),
  ('relative_humidity', 'percent'),
  ('rainfall_1h', 'mm'),
  ('wind_speed', 'km/h')
) AS c(metric, unit)
WHERE f.name = 'ViFarm Dev Farm' AND z.name IN ('Khu B', 'Khu C')
  AND u.username LIKE 'dev-manager-%'
ON CONFLICT (source_id, channel_key) DO NOTHING;

UPDATE observation o SET sensor_channel_id = sc.id
FROM sensor_channel sc
JOIN zone z ON z.id = sc.zone_id
JOIN farm f ON f.id = z.farm_id
WHERE o.source_id = sc.source_id AND o.zone_id = sc.zone_id
  AND o.metric = sc.metric AND o.unit = sc.unit
  AND o.sensor_channel_id IS NULL
  AND sc.metric IN ('air_temperature', 'relative_humidity', 'rainfall_1h', 'wind_speed')
  AND f.name = 'ViFarm Dev Farm';

INSERT INTO sensor_channel (source_id, zone_id, channel_key, metric, unit)
SELECT ds.id, z.id, 'khu-c-leaf-wetness', 'leaf_wetness_1h', 'min'
FROM zone z JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user u ON u.id = m.user_id
JOIN data_source ds ON ds.farm_id = f.id AND ds.name = 'Dev Sensor Simulator'
WHERE f.name = 'ViFarm Dev Farm' AND z.name = 'Khu C'
  AND u.username LIKE 'dev-manager-%'
ON CONFLICT (source_id, channel_key) DO NOTHING;

INSERT INTO water_source (farm_id, name, unit, status, flow_rate)
SELECT farm.id, 'Main Irrigation Tank', 'L', 'ACTIVE', 2400.000
FROM farm
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
ON CONFLICT (farm_id, name) DO NOTHING;

INSERT INTO equipment (farm_id, name, equipment_type, total_quantity, active_quantity, status)
SELECT farm.id, eq.name, eq.etype, eq.total_qty, eq.active_qty, 'ACTIVE'
FROM farm
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
CROSS JOIN (VALUES
  ('Sprayer 01', 'SPRAYER', 2, 2),
  ('Drip Pump 02', 'PUMP', 2, 1)
) AS eq(name, etype, total_qty, active_qty)
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
ON CONFLICT (farm_id, name) DO NOTHING;

INSERT INTO material (farm_id, name, material_type, unit, status, is_pesticide)
SELECT farm.id, m.name, m.mtype, m.unit, 'ACTIVE', false
FROM farm
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
CROSS JOIN (VALUES
  ('NPK 20-20-15', 'FERTILIZER', 'kg'),
  ('Trichoderma Bio', 'BIO_AGENT', 'L')
) AS m(name, mtype, unit)
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
ON CONFLICT (farm_id, name) DO NOTHING;

-- Demo 7-day observations for Monitoring charts & sparklines (only when zone has no observations yet)
INSERT INTO observation (source_id, zone_id, message_id, metric, value, unit, observed_at, received_at, quality_status)
SELECT ds.id, z.id,
  'seed-' || z.name || '-' || d.day_offset || '-' || m.metric,
  m.metric,
  m.base_val + (d.day_offset * m.step_val),
  m.unit,
  date_trunc('hour', now()) - (d.day_offset || ' days')::interval,
  date_trunc('hour', now()) - (d.day_offset || ' days')::interval,
  'VALID'
FROM zone z
JOIN farm f ON f.id = z.farm_id
JOIN manager mgr ON mgr.user_id = f.manager_id
JOIN app_user au ON au.id = mgr.user_id
JOIN data_source ds ON ds.farm_id = f.id AND ds.name = 'Dev Sensor Simulator'
CROSS JOIN generate_series(0, 6) AS d(day_offset)
CROSS JOIN (VALUES
  ('air_temperature', 25.5::numeric, 0.8::numeric, 'degC'),
  ('relative_humidity', 82.0::numeric, 1.5::numeric, 'percent'),
  ('soil_moisture_20cm', 0.125::numeric, 0.004::numeric, 'm3/m3'),
  ('soil_moisture_40cm', 0.148::numeric, 0.003::numeric, 'm3/m3'),
  ('rainfall_1h', 2.4::numeric, 0.5::numeric, 'mm')
) AS m(metric, base_val, step_val, unit)
WHERE f.name = 'ViFarm Dev Farm'
  AND au.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1 FROM observation existing_obs
    WHERE existing_obs.zone_id = z.id
      AND existing_obs.metric = m.metric
  )
ON CONFLICT DO NOTHING;

-- Demo 7-day hazard assessments for Risk & Overview pages (only when cycle has no assessments yet)
INSERT INTO hazard_assessment (
  cycle_id, damage_version_id, hazard_type, assessed_at,
  hazard_index, impact_index, risk_index, risk_level, assessment_status,
  input_snapshot, parameter_snapshot, missing_inputs, calculation_trace
)
SELECT cc.id, dmv.id, 'HEAT_STRESS',
  now() - (d.day_offset || ' days')::interval,
  CASE WHEN z.name = 'Khu C' THEN 0.78000 WHEN z.name = 'Khu B' THEN 0.55000 ELSE 0.25000 END,
  CASE WHEN z.name = 'Khu C' THEN 0.90000 WHEN z.name = 'Khu B' THEN 0.70000 ELSE 0.50000 END,
  CASE WHEN z.name = 'Khu C' THEN 0.70200 WHEN z.name = 'Khu B' THEN 0.38500 ELSE 0.12500 END,
  CASE WHEN z.name = 'Khu C' THEN 'HIGH' WHEN z.name = 'Khu B' THEN 'MEDIUM' ELSE 'LOW' END,
  'SUCCEEDED',
  '[]'::jsonb,
  '{"configVersion":"heat-v1"}'::jsonb,
  '[]'::jsonb,
  '{"observationCount":72,"coveredHours":72.0,"dominantBranch":"HOT","dhHot":28.5,"dhCold":0.0}'::jsonb
FROM crop_cycle cc
JOIN zone z ON z.id = cc.zone_id
JOIN farm f ON f.id = z.farm_id
JOIN manager mgr ON mgr.user_id = f.manager_id
JOIN app_user au ON au.id = mgr.user_id
LEFT JOIN damage_matrix_version dmv ON dmv.farm_id = f.id AND dmv.status = 'ACTIVE'
CROSS JOIN generate_series(0, 6) AS d(day_offset)
WHERE f.name = 'ViFarm Dev Farm'
  AND cc.status = 'ACTIVE'
  AND au.username LIKE 'dev-manager-%'
  AND NOT EXISTS (
    SELECT 1 FROM hazard_assessment existing_ha WHERE existing_ha.cycle_id = cc.id
  );

-- Demo workers (3 ACTIVE, 1 INACTIVE)
INSERT INTO app_user (username, email, password_hash, full_name, account_status)
SELECT w.uname, w.email, '$2a$10$demoPlaceholderHashNotForLogin0000000000000000000000', w.fname, 'ACTIVE'
FROM (VALUES
  ('dev-worker-1', 'worker1@vifarm.local', 'Nguyen Van An'),
  ('dev-worker-2', 'worker2@vifarm.local', 'Tran Thi Binh'),
  ('dev-worker-3', 'worker3@vifarm.local', 'Le Minh Cuong'),
  ('dev-worker-4', 'worker4@vifarm.local', 'Pham Quoc Khoa')
) AS w(uname, email, fname)
ON CONFLICT DO NOTHING;

INSERT INTO worker (user_id, farm_id, employment_status)
SELECT u.id, f.id, CASE WHEN u.username = 'dev-worker-4' THEN 'INACTIVE' ELSE 'ACTIVE' END
FROM app_user u
JOIN farm f ON f.name = 'ViFarm Dev Farm'
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user mu ON mu.id = m.user_id AND mu.username LIKE 'dev-manager-%'
WHERE u.username IN ('dev-worker-1', 'dev-worker-2', 'dev-worker-3', 'dev-worker-4')
ON CONFLICT (user_id) DO NOTHING;

-- Demo pending task proposals (2 PENDING)
INSERT INTO task_proposal (
  cycle_id, created_by_manager_id, source_type, task_type, title,
  earliest_start_at, latest_end_at, due_at, duration_minutes, worker_count, status
)
SELECT cc.id, f.manager_id, 'MANUAL', p.ttype, p.title,
  now() + interval '1 hour', now() + interval '6 hours', now() + interval '8 hours',
  60, 1, 'PENDING'
FROM crop_cycle cc
JOIN zone z ON z.id = cc.zone_id
JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user mu ON mu.id = m.user_id AND mu.username LIKE 'dev-manager-%'
CROSS JOIN (VALUES
  ('Khu C', 'IRRIGATION', 'Tuoi bo sung Khu C'),
  ('Dev Zone A', 'SHADING', 'Che luoi chong nang Khu A')
) AS p(zname, ttype, title)
WHERE f.name = 'ViFarm Dev Farm'
  AND z.name = p.zname
  AND cc.status = 'ACTIVE'
  AND NOT EXISTS (
    SELECT 1 FROM task_proposal tp WHERE tp.cycle_id = cc.id AND tp.title = p.title
  );

-- Demo tasks for Today's Progress (2 COMPLETED, 1 IN_PROGRESS, 1 INCOMPLETE, 1 SCHEDULED)
INSERT INTO task (
  cycle_id, task_type, title, due_at, status, approval_source,
  started_by_worker_id, actual_started_at, finished_by_worker_id, actual_finished_at, incomplete_reason
)
SELECT cc.id, t.ttype, t.title, now() + interval '4 hours', t.tstatus, 'MANUAL',
  CASE WHEN t.tstatus IN ('COMPLETED','IN_PROGRESS','INCOMPLETE') THEN w.user_id ELSE NULL END,
  CASE WHEN t.tstatus IN ('COMPLETED','IN_PROGRESS','INCOMPLETE') THEN now() - interval '2 hours' ELSE NULL END,
  CASE WHEN t.tstatus IN ('COMPLETED','INCOMPLETE') THEN w.user_id ELSE NULL END,
  CASE WHEN t.tstatus IN ('COMPLETED','INCOMPLETE') THEN now() - interval '30 minutes' ELSE NULL END,
  CASE WHEN t.tstatus = 'INCOMPLETE' THEN 'Thieu nhan cong ho tro' ELSE NULL END
FROM crop_cycle cc
JOIN zone z ON z.id = cc.zone_id
JOIN farm f ON f.id = z.farm_id
JOIN manager m ON m.user_id = f.manager_id
JOIN app_user mu ON mu.id = m.user_id AND mu.username LIKE 'dev-manager-%'
JOIN worker w ON w.farm_id = f.id AND w.employment_status = 'ACTIVE'
JOIN app_user wu ON wu.id = w.user_id AND wu.username = 'dev-worker-1'
CROSS JOIN (VALUES
  ('Dev Zone A', 'INSPECTION', 'Kiem tra am dat Khu A', 'COMPLETED'),
  ('Khu B', 'IRRIGATION', 'Tuoi nho giot Khu B', 'COMPLETED'),
  ('Khu C', 'PRUNING', 'Tia canh ca chua Khu C', 'IN_PROGRESS'),
  ('Khu B', 'SPRAYING', 'Phun che pham Khu B', 'INCOMPLETE'),
  ('Dev Zone A', 'FERTILIZING', 'Bon phan goc Khu A', 'SCHEDULED')
) AS t(zname, ttype, title, tstatus)
WHERE f.name = 'ViFarm Dev Farm'
  AND z.name = t.zname
  AND cc.status = 'ACTIVE'
  AND NOT EXISTS (
    SELECT 1 FROM task existing_t WHERE existing_t.cycle_id = cc.id AND existing_t.title = t.title
  );
