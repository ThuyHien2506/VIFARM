-- Apply once to an existing ViFarm database before starting the updated core service.
-- Historical soil observations remain unlinked and are not used for water deficit assessment.
CREATE TABLE IF NOT EXISTS zone_soil_layer (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  zone_id uuid NOT NULL REFERENCES zone(id),
  depth_from_m numeric(5,3) NOT NULL CHECK (depth_from_m >= 0),
  depth_to_m numeric(5,3) NOT NULL CHECK (depth_to_m > depth_from_m),
  field_capacity numeric(7,5) NOT NULL CHECK (field_capacity > 0 AND field_capacity <= 1),
  wilting_point numeric(7,5) NOT NULL CHECK (wilting_point >= 0 AND wilting_point < field_capacity),
  parameter_source varchar(160) NOT NULL,
  sampled_at date,
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (zone_id, depth_from_m),
  UNIQUE (zone_id, id)
);
CREATE TABLE IF NOT EXISTS sensor_channel (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id uuid NOT NULL REFERENCES data_source(id),
  zone_id uuid NOT NULL REFERENCES zone(id),
  channel_key varchar(120) NOT NULL,
  metric varchar(60) NOT NULL,
  unit varchar(24) NOT NULL,
  installation_depth_m numeric(5,3),
  depth_from_m numeric(5,3),
  depth_to_m numeric(5,3),
  status varchar(24) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
  UNIQUE (source_id, channel_key),
  CHECK (depth_from_m IS NULL OR depth_from_m >= 0),
  CHECK (depth_to_m IS NULL OR depth_to_m > depth_from_m),
  CHECK (installation_depth_m IS NULL OR
         (depth_from_m IS NOT NULL AND depth_to_m IS NOT NULL AND
          installation_depth_m >= depth_from_m AND installation_depth_m < depth_to_m))
);
ALTER TABLE observation ADD COLUMN IF NOT EXISTS sensor_channel_id uuid REFERENCES sensor_channel(id);
