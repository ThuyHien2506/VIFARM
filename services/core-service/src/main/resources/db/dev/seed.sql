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

WITH sample_observations (message_id, metric, value, unit) AS (
  VALUES
    ('dev-seed-air-temperature', 'air_temperature', 29.5::numeric, 'degC'),
    ('dev-seed-relative-humidity', 'relative_humidity', 68.0::numeric, 'percent'),
    ('dev-seed-soil-moisture', 'soil_moisture', 0.24::numeric, 'm3/m3')
)
INSERT INTO observation (
  source_id, zone_id, message_id, metric, value, unit, observed_at
)
SELECT data_source.id, zone.id, sample.message_id, sample.metric,
       sample.value, sample.unit, date_trunc('hour', CURRENT_TIMESTAMP)
FROM sample_observations sample
JOIN data_source ON data_source.name = 'Dev Sensor Simulator'
JOIN farm ON farm.id = data_source.farm_id
JOIN zone ON zone.farm_id = farm.id AND zone.name = 'Dev Zone A'
JOIN manager ON manager.user_id = farm.manager_id
JOIN app_user ON app_user.id = manager.user_id
WHERE farm.name = 'ViFarm Dev Farm'
  AND app_user.username LIKE 'dev-manager-%'
ON CONFLICT (source_id, message_id) DO NOTHING;
