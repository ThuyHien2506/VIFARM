-- Complete only the development farm's active impact matrix. Keep the old version
-- referenced by past assessments; new assessments use the complete version.
WITH retired AS (
  UPDATE damage_matrix_version d
  SET status = 'RETIRED'
  FROM farm f
  JOIN app_user u ON u.id = f.manager_id
  WHERE d.farm_id = f.id
    AND d.status = 'ACTIVE'
    AND f.name = 'ViFarm Dev Farm'
    AND u.username LIKE 'dev-manager-%'
    AND EXISTS (
      SELECT 1 FROM (VALUES
        ('LATE_BLIGHT'), ('EARLY_BLIGHT'), ('LEAF_SPOT'), ('BACTERIAL_SPOT')
      ) AS h(hazard_type)
      CROSS JOIN (VALUES
        ('INITIAL'), ('DEVELOPMENT'), ('MID_SEASON'), ('LATE_SEASON')
      ) AS s(growth_stage)
      WHERE NOT EXISTS (
        SELECT 1 FROM jsonb_array_elements(d.damage_rates) AS item
        WHERE item->>'hazardType' = h.hazard_type
          AND item->>'growthStage' = s.growth_stage
      )
    )
  RETURNING d.farm_id, d.version_no, d.damage_rates
), completed AS (
  SELECT r.farm_id, r.version_no, r.damage_rates || COALESCE((
    SELECT jsonb_agg(jsonb_build_object(
      'hazardType', h.hazard_type,
      'growthStage', s.growth_stage,
      'impactIndex', s.impact_index
    ))
    FROM (VALUES
      ('HEAT_STRESS'), ('WATER_DEFICIT'), ('LATE_BLIGHT'),
      ('EARLY_BLIGHT'), ('LEAF_SPOT'), ('BACTERIAL_SPOT')
    ) AS h(hazard_type)
    CROSS JOIN (VALUES
      ('INITIAL', 0.50), ('DEVELOPMENT', 0.70),
      ('MID_SEASON', 0.90), ('LATE_SEASON', 0.65)
    ) AS s(growth_stage, impact_index)
    WHERE NOT EXISTS (
      SELECT 1 FROM jsonb_array_elements(r.damage_rates) AS item
      WHERE item->>'hazardType' = h.hazard_type
        AND item->>'growthStage' = s.growth_stage
    )
  ), '[]'::jsonb) AS damage_rates
  FROM retired r
)
INSERT INTO damage_matrix_version (farm_id, version_no, status, effective_from, damage_rates)
SELECT c.farm_id,
  (SELECT MAX(version_no) + 1 FROM damage_matrix_version WHERE farm_id = c.farm_id),
  'ACTIVE', now(), c.damage_rates
FROM completed c;
