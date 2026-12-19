-- ViFarm database reset script, revision 2026-12-14.
-- WARNING: this removes every object and all data in the public schema
-- of the database connected to this session.
-- Run it only against a development database as its owner.
-- Identifiers use snake_case; entity names and business fields follow Appendix C.
-- Times are timestamptz (UTC in storage); schedule_date/work_date use Farm.timezone.
-- gen_random_uuid() is available in PostgreSQL 13+ without an extension.

BEGIN;
DROP SCHEMA IF EXISTS public CASCADE;
CREATE SCHEMA public;

CREATE TABLE app_user (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  username varchar(80) NOT NULL,
  email varchar(255) NOT NULL,
  password_hash text NOT NULL,
  full_name varchar(160) NOT NULL,
  phone varchar(25),
  account_status varchar(24) NOT NULL DEFAULT 'PENDING'
    CHECK (account_status IN ('PENDING','ACTIVE','LOCKED','DISABLED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (length(trim(username)) > 0), CHECK (length(trim(email)) > 0)
);
CREATE UNIQUE INDEX uq_app_user_username_ci ON app_user (lower(username));
CREATE UNIQUE INDEX uq_app_user_email_ci ON app_user (lower(email));

-- Manager and Worker are disjoint subtypes of app_user. The application must
-- create exactly one subtype with the account in the same transaction.
CREATE TABLE manager (
  user_id uuid PRIMARY KEY REFERENCES app_user(id) ON DELETE RESTRICT
);
CREATE TABLE farm (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  manager_id uuid NOT NULL REFERENCES manager(user_id),
  name varchar(160) NOT NULL,
  location text,
  latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
  longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
  timezone varchar(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  auto_approval_config jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(auto_approval_config) = 'object'),
  risk_parameters jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(risk_parameters) = 'object'),
  kc_stage_duration_defaults jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(kc_stage_duration_defaults) = 'object'),
  UNIQUE (id, manager_id)
);
CREATE TABLE worker (
  user_id uuid PRIMARY KEY REFERENCES app_user(id) ON DELETE RESTRICT,
  farm_id uuid NOT NULL REFERENCES farm(id),
  employment_status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (employment_status IN ('ACTIVE','INACTIVE','LEFT')),
  joined_at date NOT NULL DEFAULT CURRENT_DATE,
  left_at date,
  UNIQUE (farm_id, user_id),
  CHECK (left_at IS NULL OR left_at >= joined_at)
);
CREATE TABLE auth_challenge (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid REFERENCES app_user(id),
  email varchar(255) NOT NULL,
  purpose varchar(32) NOT NULL
    CHECK (purpose IN ('REGISTER','ACTIVATE','RESET_PASSWORD')),
  code_hash text NOT NULL,
  expires_at timestamptz NOT NULL,
  consumed_at timestamptz,
  attempt_count integer NOT NULL DEFAULT 0 CHECK (attempt_count >= 0)
);
CREATE INDEX ix_auth_challenge_email ON auth_challenge(lower(email), expires_at DESC);

CREATE TABLE water_source (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  name varchar(120) NOT NULL,
  unit varchar(24) NOT NULL DEFAULT 'L',
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  flow_rate numeric(14,3) CHECK (flow_rate > 0),
  UNIQUE (farm_id, id), UNIQUE (farm_id, name)
);
CREATE TABLE zone (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  primary_water_source_id uuid,
  name varchar(120) NOT NULL,
  area numeric(12,2) NOT NULL CHECK (area > 0),
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  UNIQUE (farm_id, id), UNIQUE (farm_id, name),
  FOREIGN KEY (farm_id, primary_water_source_id)
    REFERENCES water_source(farm_id, id)
);
CREATE TABLE zone_soil_layer (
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
CREATE TABLE crop_cycle (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  zone_id uuid NOT NULL REFERENCES zone(id),
  cultivar varchar(120) NOT NULL,
  planting_date date NOT NULL,
  ended_at date,
  current_stage varchar(40) NOT NULL
    CHECK (current_stage IN ('INITIAL','DEVELOPMENT','MID_SEASON','LATE_SEASON')),
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','ENDED','CANCELLED')),
  kc_stage_duration_days jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(kc_stage_duration_days) = 'object'),
  UNIQUE (zone_id, id),
  CHECK (ended_at IS NULL OR ended_at >= planting_date),
  CHECK (status <> 'ENDED' OR ended_at IS NOT NULL)
);
CREATE UNIQUE INDEX uq_crop_cycle_active_zone ON crop_cycle(zone_id)
  WHERE status = 'ACTIVE';
CREATE TABLE growth_stage_record (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  cycle_id uuid NOT NULL REFERENCES crop_cycle(id),
  stage varchar(40) NOT NULL
    CHECK (stage IN ('INITIAL','DEVELOPMENT','MID_SEASON','LATE_SEASON')),
  started_at timestamptz NOT NULL,
  recorded_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (cycle_id, started_at)
);
CREATE INDEX ix_growth_stage_cycle_time ON growth_stage_record(cycle_id, started_at DESC);

CREATE TABLE work_schedule (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  weekday smallint CHECK (weekday BETWEEN 1 AND 7), -- ISO Monday = 1
  exception_date date,
  starts_at time,
  ends_at time,
  breaks jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(breaks) = 'array'),
  is_workday boolean NOT NULL DEFAULT true,
  check_in_cutoff_minutes integer NOT NULL DEFAULT 15
    CHECK (check_in_cutoff_minutes >= 0),
  effective_from date NOT NULL,
  effective_to date,
  UNIQUE (farm_id, id),
  CHECK ((weekday IS NOT NULL) <> (exception_date IS NOT NULL)),
  CHECK (effective_to IS NULL OR effective_to >= effective_from),
  CHECK (NOT is_workday OR (starts_at IS NOT NULL AND ends_at IS NOT NULL
                             AND starts_at < ends_at)),
  CHECK (exception_date IS NULL OR exception_date >= effective_from),
  CHECK (exception_date IS NULL OR effective_to IS NULL
         OR exception_date <= effective_to)
);
CREATE INDEX ix_work_schedule_lookup
  ON work_schedule(farm_id, weekday, exception_date, effective_from DESC);
CREATE TABLE attendance (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  worker_id uuid NOT NULL REFERENCES worker(user_id),
  schedule_id uuid REFERENCES work_schedule(id),
  work_date date NOT NULL,
  checked_in_at timestamptz,
  status varchar(24) NOT NULL
    CHECK (status IN ('PRESENT','LATE','ABSENT','EXCUSED')),
  applied_start_at timestamptz,
  applied_end_at timestamptz,
  breaks_snapshot jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(breaks_snapshot) = 'array'),
  UNIQUE (worker_id, work_date),
  CHECK (applied_start_at IS NULL OR applied_end_at IS NULL
         OR applied_start_at < applied_end_at)
);

CREATE TABLE data_source (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  name varchar(120) NOT NULL,
  source_type varchar(24) NOT NULL
    CHECK (source_type IN ('API','GATEWAY','MANUAL','SIMULATOR')),
  credential_ref text, -- secret-manager key only; never the secret
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  UNIQUE (farm_id, id), UNIQUE (farm_id, name)
);
CREATE TABLE sensor_channel (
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
CREATE TABLE observation (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id uuid NOT NULL REFERENCES data_source(id),
  zone_id uuid NOT NULL REFERENCES zone(id),
  sensor_channel_id uuid REFERENCES sensor_channel(id),
  message_id varchar(160) NOT NULL,
  metric varchar(60) NOT NULL,
  value numeric(18,6) NOT NULL,
  unit varchar(24) NOT NULL,
  observed_at timestamptz NOT NULL,
  received_at timestamptz NOT NULL DEFAULT now(),
  quality_status varchar(24) NOT NULL DEFAULT 'VALID'
    CHECK (quality_status IN ('VALID','SUSPECT','INVALID')),
  UNIQUE (source_id, message_id)
);
CREATE INDEX ix_observation_zone_metric_time
  ON observation(zone_id, metric, observed_at DESC);
CREATE TABLE observation_ingest_issue (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  reported_source_id uuid,
  reported_zone_id uuid,
  message_id varchar(160),
  reason_code varchar(48) NOT NULL,
  received_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_observation_ingest_issue_source_time
  ON observation_ingest_issue(reported_source_id, received_at DESC);
CREATE TABLE forecast (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id uuid NOT NULL REFERENCES data_source(id),
  metric varchar(60) NOT NULL,
  value numeric(18,6) NOT NULL,
  unit varchar(24) NOT NULL,
  issued_at timestamptz NOT NULL,
  valid_at timestamptz NOT NULL,
  quality_status varchar(24) NOT NULL DEFAULT 'VALID'
    CHECK (quality_status IN ('VALID','SUSPECT','INVALID')),
  UNIQUE (source_id, metric, issued_at, valid_at)
);
CREATE INDEX ix_forecast_valid_time ON forecast(source_id, valid_at, issued_at DESC);
CREATE TABLE leaf_image (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  cycle_id uuid NOT NULL REFERENCES crop_cycle(id),
  uploaded_by uuid NOT NULL REFERENCES app_user(id),
  file_uri text NOT NULL,
  captured_at timestamptz NOT NULL,
  uploaded_at timestamptz NOT NULL DEFAULT now(),
  processing_status varchar(24) NOT NULL DEFAULT 'PENDING'
    CHECK (processing_status IN ('PENDING','SUCCEEDED','FAILED')),
  model_version varchar(80),
  predicted_class varchar(80),
  confidence numeric(6,5) CHECK (confidence BETWEEN 0 AND 1),
  class_scores jsonb CHECK (class_scores IS NULL OR jsonb_typeof(class_scores) = 'object'),
  inferred_at timestamptz,
  UNIQUE (id, cycle_id)
);
CREATE INDEX ix_leaf_image_cycle_time ON leaf_image(cycle_id, captured_at DESC);

CREATE TABLE damage_matrix_version (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  version_no integer NOT NULL CHECK (version_no > 0),
  status varchar(24) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
  effective_from timestamptz,
  damage_rates jsonb NOT NULL CHECK (jsonb_typeof(damage_rates) = 'array'),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (farm_id, version_no),
  CHECK (status <> 'ACTIVE' OR effective_from IS NOT NULL)
);
CREATE UNIQUE INDEX uq_damage_matrix_active ON damage_matrix_version(farm_id)
  WHERE status = 'ACTIVE';
CREATE TABLE hazard_assessment (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  cycle_id uuid NOT NULL REFERENCES crop_cycle(id),
  image_id uuid REFERENCES leaf_image(id),
  damage_version_id uuid REFERENCES damage_matrix_version(id),
  hazard_type varchar(60) NOT NULL,
  assessed_at timestamptz NOT NULL DEFAULT now(),
  hazard_index numeric(6,5) CHECK (hazard_index BETWEEN 0 AND 1),
  impact_index numeric(6,5) CHECK (impact_index BETWEEN 0 AND 1),
  risk_index numeric(6,5) CHECK (risk_index BETWEEN 0 AND 1),
  risk_level varchar(24),
  assessment_status varchar(24) NOT NULL
    CHECK (assessment_status IN ('SUCCEEDED','INSUFFICIENT_DATA','FAILED')),
  input_snapshot jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(input_snapshot) = 'array'),
  parameter_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(parameter_snapshot) = 'object'),
  missing_inputs jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(missing_inputs) = 'array'),
  calculation_trace jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(calculation_trace) = 'object'),
  FOREIGN KEY (image_id, cycle_id) REFERENCES leaf_image(id, cycle_id)
);
CREATE INDEX ix_hazard_assessment_cycle_type_time
  ON hazard_assessment(cycle_id, hazard_type, assessed_at DESC);

CREATE TABLE equipment (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  name varchar(120) NOT NULL,
  equipment_type varchar(60) NOT NULL,
  total_quantity integer NOT NULL DEFAULT 0 CHECK (total_quantity >= 0),
  active_quantity integer NOT NULL DEFAULT 0 CHECK (active_quantity >= 0),
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  capability jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(capability) = 'object'),
  UNIQUE (farm_id, id), UNIQUE (farm_id, name),
  CHECK (active_quantity <= total_quantity)
);
CREATE TABLE material (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  name varchar(160) NOT NULL,
  material_type varchar(60) NOT NULL,
  unit varchar(24) NOT NULL,
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  is_pesticide boolean NOT NULL DEFAULT false,
  phi_days integer CHECK (phi_days >= 0),
  rainfast_minutes integer CHECK (rainfast_minutes >= 0),
  minimum_reapplication_days integer CHECK (minimum_reapplication_days >= 0),
  UNIQUE (farm_id, id), UNIQUE (farm_id, name),
  CHECK (NOT is_pesticide OR phi_days IS NOT NULL),
  CHECK (is_pesticide OR (phi_days IS NULL AND rainfast_minutes IS NULL
                          AND minimum_reapplication_days IS NULL))
);
CREATE TABLE task_template (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  task_type varchar(60) NOT NULL,
  title_default varchar(160) NOT NULL,
  description_default text,
  duration_minutes integer NOT NULL CHECK (duration_minutes > 0),
  relative_due_days integer CHECK (relative_due_days >= 0),
  worker_count integer NOT NULL CHECK (worker_count > 0),
  environment_constraints jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(environment_constraints) = 'object'),
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  UNIQUE (farm_id, id)
);
-- Concrete resource identities/quantities from the EER, not generic resource rows.
CREATE TABLE template_material (
  template_id uuid NOT NULL REFERENCES task_template(id) ON DELETE CASCADE,
  material_id uuid NOT NULL REFERENCES material(id),
  quantity_required numeric(14,3) NOT NULL CHECK (quantity_required > 0),
  PRIMARY KEY (template_id, material_id)
);
CREATE TABLE template_equipment (
  template_id uuid NOT NULL REFERENCES task_template(id) ON DELETE CASCADE,
  equipment_id uuid NOT NULL REFERENCES equipment(id),
  quantity_required integer NOT NULL CHECK (quantity_required > 0),
  PRIMARY KEY (template_id, equipment_id)
);

CREATE TABLE risk_rule (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  name varchar(160) NOT NULL,
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (farm_id, id)
);
CREATE TABLE rule_version (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  rule_id uuid NOT NULL REFERENCES risk_rule(id),
  version_no integer NOT NULL CHECK (version_no > 0),
  event_type varchar(60) NOT NULL,
  zone_scope jsonb NOT NULL DEFAULT '"ALL"'::jsonb,
  stage_scope jsonb NOT NULL DEFAULT '"ALL"'::jsonb,
  conditions jsonb NOT NULL CHECK (jsonb_typeof(conditions) = 'object'),
  actions jsonb NOT NULL CHECK (jsonb_typeof(actions) = 'array'),
  effective_from timestamptz,
  status varchar(24) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
  UNIQUE (rule_id, version_no),
  CHECK (status <> 'ACTIVE' OR effective_from IS NOT NULL)
);
CREATE UNIQUE INDEX uq_rule_active_version ON rule_version(rule_id)
  WHERE status = 'ACTIVE';
CREATE TABLE rule_evaluation (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  rule_version_id uuid NOT NULL REFERENCES rule_version(id),
  cycle_id uuid NOT NULL REFERENCES crop_cycle(id),
  event_type varchar(60) NOT NULL,
  evaluated_at timestamptz NOT NULL DEFAULT now(),
  matched boolean NOT NULL,
  reason text,
  UNIQUE (id, cycle_id)
);
CREATE INDEX ix_rule_evaluation_cycle_time ON rule_evaluation(cycle_id, evaluated_at DESC);
CREATE TABLE rule_evaluation_assessment (
  evaluation_id uuid NOT NULL REFERENCES rule_evaluation(id) ON DELETE CASCADE,
  assessment_id uuid NOT NULL REFERENCES hazard_assessment(id),
  PRIMARY KEY (evaluation_id, assessment_id)
);
CREATE TABLE recurring_rule (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  name varchar(160) NOT NULL,
  status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','INACTIVE')),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (farm_id, id)
);
CREATE TABLE recurring_rule_version (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  recurring_rule_id uuid NOT NULL REFERENCES recurring_rule(id),
  version_no integer NOT NULL CHECK (version_no > 0),
  anchor_date date,
  repeat_unit varchar(24) NOT NULL
    CHECK (repeat_unit IN ('DAY','WEEK','STAGE')),
  repeat_interval integer CHECK (repeat_interval > 0),
  zone_scope jsonb NOT NULL DEFAULT '"ALL"'::jsonb,
  stage_scope jsonb NOT NULL DEFAULT '"ALL"'::jsonb,
  action_spec jsonb NOT NULL CHECK (jsonb_typeof(action_spec) = 'object'),
  effective_from date NOT NULL,
  effective_to date,
  status varchar(24) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
  UNIQUE (recurring_rule_id, version_no),
  CHECK (repeat_unit = 'STAGE' OR
         (anchor_date IS NOT NULL AND repeat_interval IS NOT NULL)),
  CHECK (effective_to IS NULL OR effective_to >= effective_from)
);
CREATE UNIQUE INDEX uq_recurring_active_version
  ON recurring_rule_version(recurring_rule_id) WHERE status = 'ACTIVE';

CREATE TABLE task_proposal (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  cycle_id uuid NOT NULL REFERENCES crop_cycle(id),
  template_id uuid REFERENCES task_template(id),
  evaluation_id uuid REFERENCES rule_evaluation(id),
  recurring_version_id uuid REFERENCES recurring_rule_version(id),
  created_by_manager_id uuid REFERENCES manager(user_id),
  source_type varchar(24) NOT NULL
    CHECK (source_type IN ('RULE','RECURRING','MANUAL')),
  action_key varchar(100),
  occurrence_key varchar(160),
  task_type varchar(60) NOT NULL,
  title varchar(160) NOT NULL,
  description text,
  earliest_start_at timestamptz NOT NULL,
  latest_end_at timestamptz NOT NULL,
  due_at timestamptz NOT NULL,
  duration_minutes integer NOT NULL CHECK (duration_minutes > 0),
  worker_count integer NOT NULL CHECK (worker_count > 0),
  target_hazards jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(target_hazards) = 'array'),
  environment_constraints jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(environment_constraints) = 'object'),
  spec_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(spec_snapshot) = 'object'),
  status varchar(24) NOT NULL DEFAULT 'PENDING'
    CHECK (status IN ('PENDING','INVALIDATED','APPROVED')),
  invalidated_at timestamptz,
  invalidation_reason varchar(80),
  UNIQUE (id, cycle_id),
  CHECK (earliest_start_at < latest_end_at),
  CHECK (earliest_start_at + duration_minutes * interval '1 minute' <= latest_end_at),
  CHECK (due_at >= earliest_start_at),
  CHECK ((status = 'INVALIDATED') = (invalidated_at IS NOT NULL)),
  CHECK ((status = 'INVALIDATED') = (invalidation_reason IS NOT NULL)),
  CHECK (
    (source_type = 'RULE' AND evaluation_id IS NOT NULL AND action_key IS NOT NULL
       AND recurring_version_id IS NULL AND created_by_manager_id IS NULL
       AND occurrence_key IS NULL)
    OR (source_type = 'RECURRING' AND recurring_version_id IS NOT NULL
       AND occurrence_key IS NOT NULL AND evaluation_id IS NULL
       AND created_by_manager_id IS NULL AND action_key IS NULL)
    OR (source_type = 'MANUAL' AND created_by_manager_id IS NOT NULL
       AND evaluation_id IS NULL AND recurring_version_id IS NULL
       AND action_key IS NULL AND occurrence_key IS NULL)
  ),
  FOREIGN KEY (evaluation_id, cycle_id) REFERENCES rule_evaluation(id, cycle_id)
);
CREATE UNIQUE INDEX uq_proposal_rule_action
  ON task_proposal(evaluation_id, cycle_id, action_key)
  WHERE source_type = 'RULE';
CREATE UNIQUE INDEX uq_proposal_recurring_occurrence
  ON task_proposal(recurring_version_id, cycle_id, occurrence_key)
  WHERE source_type = 'RECURRING';
CREATE INDEX ix_proposal_pending_window
  ON task_proposal(cycle_id, earliest_start_at, latest_end_at)
  WHERE status = 'PENDING';
CREATE TABLE proposal_material (
  proposal_id uuid NOT NULL REFERENCES task_proposal(id) ON DELETE CASCADE,
  material_id uuid NOT NULL REFERENCES material(id),
  quantity_required numeric(14,3) NOT NULL CHECK (quantity_required > 0),
  PRIMARY KEY (proposal_id, material_id)
);
CREATE TABLE proposal_equipment (
  proposal_id uuid NOT NULL REFERENCES task_proposal(id) ON DELETE CASCADE,
  equipment_id uuid NOT NULL REFERENCES equipment(id),
  quantity_required integer NOT NULL CHECK (quantity_required > 0),
  PRIMARY KEY (proposal_id, equipment_id)
);
CREATE TABLE proposal_bundle (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  cycle_id uuid NOT NULL REFERENCES crop_cycle(id),
  formed_at timestamptz NOT NULL DEFAULT now(),
  task_type varchar(60) NOT NULL,
  earliest_start_at timestamptz NOT NULL,
  latest_end_at timestamptz NOT NULL,
  duration_minutes integer NOT NULL CHECK (duration_minutes > 0),
  worker_count integer NOT NULL CHECK (worker_count > 0),
  merged_resource_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(merged_resource_snapshot) = 'object'),
  status varchar(24) NOT NULL DEFAULT 'CURRENT'
    CHECK (status IN ('CURRENT','SUPERSEDED','APPROVED')),
  UNIQUE (id, cycle_id),
  CHECK (earliest_start_at + duration_minutes * interval '1 minute' <= latest_end_at)
);
CREATE TABLE proposal_bundle_member (
  bundle_id uuid NOT NULL,
  proposal_id uuid NOT NULL,
  cycle_id uuid NOT NULL,
  PRIMARY KEY (bundle_id, proposal_id),
  FOREIGN KEY (bundle_id, cycle_id) REFERENCES proposal_bundle(id, cycle_id),
  FOREIGN KEY (proposal_id, cycle_id) REFERENCES task_proposal(id, cycle_id)
);
CREATE INDEX ix_bundle_member_proposal ON proposal_bundle_member(proposal_id);

CREATE TABLE priority_policy_version (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  version_no integer NOT NULL CHECK (version_no > 0),
  w_h numeric(7,6) NOT NULL CHECK (w_h BETWEEN 0 AND 1),
  w_i numeric(7,6) NOT NULL CHECK (w_i BETWEEN 0 AND 1),
  w_u numeric(7,6) NOT NULL CHECK (w_u BETWEEN 0 AND 1),
  w_a numeric(7,6) NOT NULL CHECK (w_a BETWEEN 0 AND 1),
  pairwise_matrix jsonb NOT NULL CHECK (jsonb_typeof(pairwise_matrix) = 'object'),
  consistency_ratio numeric(7,6) NOT NULL CHECK (consistency_ratio >= 0),
  effective_from timestamptz,
  status varchar(24) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
  UNIQUE (farm_id, version_no),
  CHECK (abs(w_h + w_i + w_u + w_a - 1) <= 0.00001),
  CHECK (status <> 'ACTIVE' OR effective_from IS NOT NULL)
);
CREATE UNIQUE INDEX uq_priority_active_version ON priority_policy_version(farm_id)
  WHERE status = 'ACTIVE';
CREATE TABLE priority_score (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  bundle_id uuid NOT NULL REFERENCES proposal_bundle(id),
  policy_version_id uuid NOT NULL REFERENCES priority_policy_version(id),
  calculated_at timestamptz NOT NULL DEFAULT now(),
  hazard_score numeric(7,6) CHECK (hazard_score BETWEEN 0 AND 1),
  urgency_score numeric(7,6) CHECK (urgency_score BETWEEN 0 AND 1),
  area_score numeric(7,6) CHECK (area_score BETWEEN 0 AND 1),
  total_score numeric(7,6) NOT NULL CHECK (total_score BETWEEN 0 AND 1),
  hazard_contributions jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(hazard_contributions) = 'array'),
  criterion_trace jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(criterion_trace) = 'object')
);
CREATE INDEX ix_priority_score_bundle_time ON priority_score(bundle_id, calculated_at DESC);

CREATE TABLE schedule_run (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  schedule_date date NOT NULL,
  requested_at timestamptz NOT NULL DEFAULT now(),
  started_at timestamptz,
  finished_at timestamptz,
  solver_status varchar(24) NOT NULL DEFAULT 'PENDING'
    CHECK (solver_status IN ('PENDING','FEASIBLE','INFEASIBLE','UNKNOWN','ERROR')),
  time_limit_seconds integer NOT NULL CHECK (time_limit_seconds > 0),
  UNIQUE (id, farm_id, schedule_date),
  CHECK (started_at IS NULL OR finished_at IS NULL OR started_at <= finished_at)
);
CREATE INDEX ix_schedule_run_farm_day ON schedule_run(farm_id, schedule_date, requested_at DESC);
CREATE TABLE task (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  cycle_id uuid NOT NULL REFERENCES crop_cycle(id),
  origin_bundle_id uuid,
  -- approved_candidate_id FK is installed after run_candidate is created.
  approved_candidate_id uuid,
  task_type varchar(60) NOT NULL,
  title varchar(160) NOT NULL,
  description text,
  earliest_start_at timestamptz,
  due_at timestamptz NOT NULL,
  status varchar(24) NOT NULL DEFAULT 'SCHEDULED'
    CHECK (status IN ('SCHEDULED','IN_PROGRESS','COMPLETED','INCOMPLETE','CANCELLED')),
  approved_at timestamptz NOT NULL DEFAULT now(),
  approval_source varchar(24) NOT NULL
    CHECK (approval_source IN ('MANUAL','AUTO')),
  applied_auto_config jsonb
    CHECK (applied_auto_config IS NULL OR jsonb_typeof(applied_auto_config) = 'object'),
  started_by_worker_id uuid REFERENCES worker(user_id),
  actual_started_at timestamptz,
  actual_finished_at timestamptz,
  finished_by_worker_id uuid REFERENCES worker(user_id),
  incomplete_reason text,
  completed_work_note text,
  sprayed_at timestamptz,
  completion_image_uri text,
  approved_resource_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(approved_resource_snapshot) = 'object'),
  UNIQUE (id, cycle_id),
  CHECK ((approval_source = 'AUTO') = (applied_auto_config IS NOT NULL)),
  CHECK (actual_started_at IS NULL OR started_by_worker_id IS NOT NULL),
  CHECK (actual_finished_at IS NULL OR (actual_started_at IS NOT NULL
                                     AND finished_by_worker_id IS NOT NULL
                                     AND actual_finished_at >= actual_started_at)),
  CHECK (status NOT IN ('COMPLETED','INCOMPLETE') OR actual_finished_at IS NOT NULL),
  CHECK (status <> 'INCOMPLETE' OR incomplete_reason IS NOT NULL),
  CHECK (status <> 'CANCELLED' OR actual_started_at IS NULL),
  FOREIGN KEY (origin_bundle_id, cycle_id)
    REFERENCES proposal_bundle(id, cycle_id)
);
CREATE UNIQUE INDEX uq_task_origin_bundle ON task(origin_bundle_id)
  WHERE origin_bundle_id IS NOT NULL;
CREATE INDEX ix_task_cycle_status ON task(cycle_id, status, due_at);
CREATE TABLE run_candidate (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  run_id uuid NOT NULL REFERENCES schedule_run(id),
  bundle_id uuid REFERENCES proposal_bundle(id),
  existing_task_id uuid REFERENCES task(id),
  score_id uuid REFERENCES priority_score(id),
  selected boolean NOT NULL DEFAULT false,
  unscheduled_reason varchar(100),
  priority_value numeric(7,6) CHECK (priority_value BETWEEN 0 AND 1),
  score_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(score_snapshot) = 'object'),
  resource_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(resource_snapshot) = 'object'),
  earliest_start_at timestamptz NOT NULL,
  latest_end_at timestamptz NOT NULL,
  duration_minutes integer NOT NULL CHECK (duration_minutes > 0),
  planned_start_at timestamptz,
  planned_end_at timestamptz,
  pinned_start_at timestamptz,
  UNIQUE (run_id, id),
  CHECK ((bundle_id IS NOT NULL) <> (existing_task_id IS NOT NULL)),
  CHECK (bundle_id IS NOT NULL OR score_id IS NULL),
  CHECK (earliest_start_at + duration_minutes * interval '1 minute' <= latest_end_at),
  CHECK ((planned_start_at IS NULL) = (planned_end_at IS NULL)),
  CHECK (NOT selected OR (planned_start_at IS NOT NULL AND unscheduled_reason IS NULL)),
  CHECK (selected OR planned_start_at IS NULL),
  CHECK (planned_start_at IS NULL OR (planned_start_at >= earliest_start_at
           AND planned_end_at <= latest_end_at
           AND planned_end_at = planned_start_at + duration_minutes * interval '1 minute'))
);
CREATE UNIQUE INDEX uq_run_candidate_bundle ON run_candidate(run_id, bundle_id)
  WHERE bundle_id IS NOT NULL;
CREATE UNIQUE INDEX uq_run_candidate_task ON run_candidate(run_id, existing_task_id)
  WHERE existing_task_id IS NOT NULL;
ALTER TABLE task ADD CONSTRAINT fk_task_approved_candidate
  FOREIGN KEY (approved_candidate_id) REFERENCES run_candidate(id);
CREATE TABLE run_candidate_worker (
  candidate_id uuid NOT NULL REFERENCES run_candidate(id) ON DELETE CASCADE,
  worker_id uuid NOT NULL REFERENCES worker(user_id),
  PRIMARY KEY (candidate_id, worker_id)
);
CREATE INDEX ix_run_candidate_worker_worker ON run_candidate_worker(worker_id);
CREATE TABLE plan_version (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  farm_id uuid NOT NULL REFERENCES farm(id),
  run_id uuid NOT NULL UNIQUE,
  schedule_date date NOT NULL,
  version_no integer NOT NULL CHECK (version_no > 0),
  status varchar(24) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT','APPROVED','SUPERSEDED','REJECTED')),
  saved_at timestamptz NOT NULL DEFAULT now(),
  approved_at timestamptz,
  approval_source varchar(24)
    CHECK (approval_source IN ('MANUAL','AUTO')),
  UNIQUE (farm_id, schedule_date, version_no),
  UNIQUE (id, farm_id, schedule_date),
  FOREIGN KEY (run_id, farm_id, schedule_date)
    REFERENCES schedule_run(id, farm_id, schedule_date),
  CHECK (status <> 'APPROVED' OR approved_at IS NOT NULL),
  CHECK (status <> 'DRAFT' OR approved_at IS NULL)
);
CREATE UNIQUE INDEX uq_plan_approved_farm_day ON plan_version(farm_id, schedule_date)
  WHERE status = 'APPROVED';
CREATE TABLE assignment (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  plan_version_id uuid NOT NULL REFERENCES plan_version(id),
  task_id uuid NOT NULL REFERENCES task(id),
  candidate_id uuid UNIQUE REFERENCES run_candidate(id),
  planned_start_at timestamptz NOT NULL,
  planned_end_at timestamptz NOT NULL,
  pinned_start_at timestamptz,
  worker_count integer NOT NULL CHECK (worker_count > 0),
  allocation_status varchar(24) NOT NULL DEFAULT 'ACTIVE'
    CHECK (allocation_status IN ('ACTIVE','SUPERSEDED','RELEASED')),
  UNIQUE (plan_version_id, task_id),
  CHECK (planned_start_at < planned_end_at),
  CHECK (pinned_start_at IS NULL OR pinned_start_at = planned_start_at)
);
CREATE INDEX ix_assignment_task ON assignment(task_id);
CREATE TABLE assignment_worker (
  assignment_id uuid NOT NULL REFERENCES assignment(id) ON DELETE CASCADE,
  worker_id uuid NOT NULL REFERENCES worker(user_id),
  PRIMARY KEY (assignment_id, worker_id)
);
CREATE INDEX ix_assignment_worker_worker ON assignment_worker(worker_id);
CREATE TABLE assignment_equipment (
  assignment_id uuid NOT NULL REFERENCES assignment(id) ON DELETE CASCADE,
  equipment_id uuid NOT NULL REFERENCES equipment(id),
  quantity_allocated integer NOT NULL CHECK (quantity_allocated > 0),
  PRIMARY KEY (assignment_id, equipment_id)
);
CREATE TABLE assignment_material (
  assignment_id uuid NOT NULL REFERENCES assignment(id) ON DELETE CASCADE,
  material_id uuid NOT NULL REFERENCES material(id),
  quantity_reserved numeric(14,3) NOT NULL CHECK (quantity_reserved > 0),
  PRIMARY KEY (assignment_id, material_id)
);
CREATE TABLE assignment_water (
  assignment_id uuid NOT NULL REFERENCES assignment(id) ON DELETE CASCADE,
  source_id uuid NOT NULL REFERENCES water_source(id),
  quantity_reserved numeric(14,3) NOT NULL CHECK (quantity_reserved > 0),
  PRIMARY KEY (assignment_id, source_id)
);

CREATE TABLE inventory_movement (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  material_id uuid NOT NULL REFERENCES material(id),
  task_id uuid REFERENCES task(id),
  movement_type varchar(32) NOT NULL
    CHECK (movement_type IN ('RECEIPT','ADJUSTMENT','CONSUMPTION')),
  quantity_delta numeric(14,3) NOT NULL CHECK (quantity_delta <> 0),
  occurred_at timestamptz NOT NULL DEFAULT now(),
  reason text,
  operation_key varchar(160) NOT NULL UNIQUE,
  CHECK (movement_type <> 'RECEIPT' OR quantity_delta > 0),
  CHECK (movement_type <> 'CONSUMPTION' OR (quantity_delta < 0 AND task_id IS NOT NULL))
);
CREATE INDEX ix_inventory_movement_material_time
  ON inventory_movement(material_id, occurred_at DESC);
CREATE TABLE water_movement (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id uuid NOT NULL REFERENCES water_source(id),
  task_id uuid REFERENCES task(id),
  movement_type varchar(32) NOT NULL
    CHECK (movement_type IN ('REFILL','ADJUSTMENT','CONSUMPTION')),
  quantity_delta numeric(14,3) NOT NULL CHECK (quantity_delta <> 0),
  occurred_at timestamptz NOT NULL DEFAULT now(),
  reason text,
  operation_key varchar(160) NOT NULL UNIQUE,
  CHECK (movement_type <> 'REFILL' OR quantity_delta > 0),
  CHECK (movement_type <> 'CONSUMPTION' OR (quantity_delta < 0 AND task_id IS NOT NULL))
);
CREATE INDEX ix_water_movement_source_time
  ON water_movement(source_id, occurred_at DESC);

CREATE TABLE scenario (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  reference_plan_version_id uuid NOT NULL REFERENCES plan_version(id),
  created_by uuid NOT NULL REFERENCES manager(user_id),
  name varchar(160) NOT NULL,
  schedule_date date NOT NULL,
  assumptions jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(assumptions) = 'object'),
  solver_status varchar(24) NOT NULL
    CHECK (solver_status IN ('FEASIBLE','INFEASIBLE','UNKNOWN','ERROR')),
  comparison_metrics jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(comparison_metrics) = 'object'),
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE scenario_allocation (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  scenario_id uuid NOT NULL REFERENCES scenario(id) ON DELETE CASCADE,
  candidate_id uuid REFERENCES run_candidate(id),
  candidate_key varchar(160) NOT NULL,
  selected boolean NOT NULL,
  planned_start_at timestamptz,
  planned_end_at timestamptz,
  resource_result jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(resource_result) = 'object'),
  UNIQUE (scenario_id, candidate_key),
  CHECK ((planned_start_at IS NULL) = (planned_end_at IS NULL)),
  CHECK (NOT selected OR (planned_start_at IS NOT NULL
                          AND planned_start_at < planned_end_at))
);
CREATE TABLE notification (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  recipient_user_id uuid NOT NULL REFERENCES app_user(id),
  task_id uuid REFERENCES task(id),
  plan_version_id uuid REFERENCES plan_version(id),
  assessment_id uuid REFERENCES hazard_assessment(id),
  type varchar(40) NOT NULL,
  title varchar(160) NOT NULL,
  body text NOT NULL,
  delivery_status varchar(24) NOT NULL DEFAULT 'PENDING'
    CHECK (delivery_status IN ('PENDING','SENT','FAILED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  sent_at timestamptz,
  read_at timestamptz,
  CHECK (num_nonnulls(task_id, plan_version_id, assessment_id) <= 1),
  CHECK (sent_at IS NULL OR sent_at >= created_at),
  CHECK (read_at IS NULL OR sent_at IS NOT NULL)
);
CREATE INDEX ix_notification_recipient ON notification(recipient_user_id, created_at DESC);
CREATE TABLE audit_log (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  actor_user_id uuid REFERENCES app_user(id),
  farm_id uuid REFERENCES farm(id),
  entity_type varchar(80) NOT NULL,
  entity_identifier varchar(160) NOT NULL,
  action varchar(60) NOT NULL,
  occurred_at timestamptz NOT NULL DEFAULT now(),
  operation_key varchar(160) NOT NULL UNIQUE,
  changes jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(changes) = 'array')
);
CREATE INDEX ix_audit_entity ON audit_log(entity_type, entity_identifier, occurred_at DESC);

-- Cross-row rules that cannot be expressed by a single-column FK.
CREATE FUNCTION check_user_subtype() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_TABLE_NAME = 'manager' AND EXISTS
       (SELECT 1 FROM worker WHERE user_id = NEW.user_id) THEN
    RAISE EXCEPTION 'User % is already a Worker', NEW.user_id;
  ELSIF TG_TABLE_NAME = 'worker' AND EXISTS
       (SELECT 1 FROM manager WHERE user_id = NEW.user_id) THEN
    RAISE EXCEPTION 'User % is already a Manager', NEW.user_id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_manager_disjoint BEFORE INSERT OR UPDATE ON manager
  FOR EACH ROW EXECUTE FUNCTION check_user_subtype();
CREATE TRIGGER tr_worker_disjoint BEFORE INSERT OR UPDATE ON worker
  FOR EACH ROW EXECUTE FUNCTION check_user_subtype();

CREATE FUNCTION check_observation_farm() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM data_source ds JOIN zone z ON z.farm_id = ds.farm_id
    WHERE ds.id = NEW.source_id AND z.id = NEW.zone_id
  ) THEN
    RAISE EXCEPTION 'Observation source and Zone must belong to the same Farm';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_observation_farm BEFORE INSERT OR UPDATE ON observation
  FOR EACH ROW EXECUTE FUNCTION check_observation_farm();

CREATE FUNCTION check_rule_evaluation_farm() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM rule_version v JOIN risk_rule r ON r.id = v.rule_id
    JOIN zone z ON z.farm_id = r.farm_id
    JOIN crop_cycle c ON c.zone_id = z.id
    WHERE v.id = NEW.rule_version_id AND c.id = NEW.cycle_id
  ) THEN
    RAISE EXCEPTION 'Rule and evaluation CropCycle must belong to the same Farm';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_rule_evaluation_farm BEFORE INSERT OR UPDATE ON rule_evaluation
  FOR EACH ROW EXECUTE FUNCTION check_rule_evaluation_farm();

CREATE FUNCTION check_proposal_context() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE proposal_farm uuid;
BEGIN
  SELECT z.farm_id INTO proposal_farm FROM crop_cycle c
  JOIN zone z ON z.id = c.zone_id WHERE c.id = NEW.cycle_id;
  IF NEW.template_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM task_template WHERE id = NEW.template_id
      AND farm_id = proposal_farm
  ) THEN
    RAISE EXCEPTION 'Proposal Template belongs to a different Farm';
  END IF;
  IF NEW.recurring_version_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM recurring_rule_version v JOIN recurring_rule r
      ON r.id = v.recurring_rule_id
    WHERE v.id = NEW.recurring_version_id AND r.farm_id = proposal_farm
  ) THEN
    RAISE EXCEPTION 'Recurring Rule belongs to a different Farm';
  END IF;
  IF NEW.created_by_manager_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM farm WHERE id = proposal_farm
      AND manager_id = NEW.created_by_manager_id
  ) THEN
    RAISE EXCEPTION 'Manual proposal Manager does not manage the Farm';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_proposal_context BEFORE INSERT OR UPDATE ON task_proposal
  FOR EACH ROW EXECUTE FUNCTION check_proposal_context();

CREATE FUNCTION check_evaluation_assessment_cycle() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM rule_evaluation e JOIN hazard_assessment h
      ON h.id = NEW.assessment_id AND h.cycle_id = e.cycle_id
    WHERE e.id = NEW.evaluation_id
  ) THEN
    RAISE EXCEPTION 'Assessment and evaluation must belong to the same CropCycle';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_evaluation_assessment_cycle
  BEFORE INSERT OR UPDATE ON rule_evaluation_assessment
  FOR EACH ROW EXECUTE FUNCTION check_evaluation_assessment_cycle();

-- A proposal may appear in old bundles, but only one CURRENT bundle.
CREATE FUNCTION check_current_bundle_member() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE bundle_status varchar(24);
BEGIN
  PERFORM 1 FROM task_proposal WHERE id = NEW.proposal_id FOR UPDATE;
  SELECT status INTO bundle_status FROM proposal_bundle WHERE id = NEW.bundle_id;
  IF bundle_status = 'CURRENT' AND EXISTS (
    SELECT 1 FROM proposal_bundle_member bm
    JOIN proposal_bundle b ON b.id = bm.bundle_id
    WHERE bm.proposal_id = NEW.proposal_id
      AND bm.bundle_id <> NEW.bundle_id AND b.status = 'CURRENT'
  ) THEN
    RAISE EXCEPTION 'Proposal % already belongs to a current bundle', NEW.proposal_id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_current_bundle_member BEFORE INSERT OR UPDATE
  ON proposal_bundle_member FOR EACH ROW EXECUTE FUNCTION check_current_bundle_member();

CREATE FUNCTION check_bundle_reactivation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NEW.status = 'CURRENT' AND OLD.status <> 'CURRENT' AND EXISTS (
    SELECT 1 FROM proposal_bundle_member mine
    JOIN proposal_bundle_member other ON other.proposal_id = mine.proposal_id
    JOIN proposal_bundle b ON b.id = other.bundle_id
    WHERE mine.bundle_id = NEW.id AND other.bundle_id <> NEW.id
      AND b.status = 'CURRENT'
  ) THEN
    RAISE EXCEPTION 'A proposal in bundle % has another current bundle', NEW.id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_bundle_reactivation BEFORE UPDATE OF status ON proposal_bundle
  FOR EACH ROW EXECUTE FUNCTION check_bundle_reactivation();

CREATE FUNCTION check_run_candidate_context() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE farm_of_run uuid;
BEGIN
  SELECT farm_id INTO farm_of_run FROM schedule_run WHERE id = NEW.run_id;
  IF NEW.bundle_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM proposal_bundle b JOIN crop_cycle c ON c.id = b.cycle_id
    JOIN zone z ON z.id = c.zone_id
    WHERE b.id = NEW.bundle_id AND z.farm_id = farm_of_run
  ) THEN
    RAISE EXCEPTION 'Bundle belongs to a different Farm';
  END IF;
  IF NEW.existing_task_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM task t JOIN crop_cycle c ON c.id = t.cycle_id
    JOIN zone z ON z.id = c.zone_id
    WHERE t.id = NEW.existing_task_id AND z.farm_id = farm_of_run
  ) THEN
    RAISE EXCEPTION 'Task belongs to a different Farm';
  END IF;
  IF NEW.score_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM priority_score WHERE id = NEW.score_id
      AND bundle_id = NEW.bundle_id
  ) THEN
    RAISE EXCEPTION 'Score must belong to the candidate Bundle';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_run_candidate_context BEFORE INSERT OR UPDATE ON run_candidate
  FOR EACH ROW EXECUTE FUNCTION check_run_candidate_context();

CREATE FUNCTION check_assignment_context() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE plan_farm uuid; plan_run uuid;
BEGIN
  SELECT farm_id, run_id INTO plan_farm, plan_run
    FROM plan_version WHERE id = NEW.plan_version_id;
  IF NOT EXISTS (
    SELECT 1 FROM task t JOIN crop_cycle c ON c.id = t.cycle_id
    JOIN zone z ON z.id = c.zone_id
    WHERE t.id = NEW.task_id AND z.farm_id = plan_farm
  ) THEN
    RAISE EXCEPTION 'Assignment Task belongs to a different Farm';
  END IF;
  IF NEW.candidate_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM run_candidate rc WHERE rc.id = NEW.candidate_id
      AND rc.run_id = plan_run AND rc.selected
      AND (rc.existing_task_id = NEW.task_id
           OR (rc.bundle_id IS NOT NULL AND EXISTS
             (SELECT 1 FROM task t WHERE t.id = NEW.task_id
                AND t.origin_bundle_id = rc.bundle_id)))
  ) THEN
    RAISE EXCEPTION 'Assignment candidate must be selected in the Plan Run';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_assignment_context BEFORE INSERT OR UPDATE ON assignment
  FOR EACH ROW EXECUTE FUNCTION check_assignment_context();

CREATE FUNCTION check_worker_farm() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE expected_farm uuid;
BEGIN
  IF TG_TABLE_NAME = 'run_candidate_worker' THEN
    SELECT sr.farm_id INTO expected_farm FROM run_candidate rc
    JOIN schedule_run sr ON sr.id = rc.run_id WHERE rc.id = NEW.candidate_id;
  ELSE
    SELECT p.farm_id INTO expected_farm FROM assignment a
    JOIN plan_version p ON p.id = a.plan_version_id
    WHERE a.id = NEW.assignment_id;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM worker w WHERE w.user_id = NEW.worker_id
                   AND w.farm_id = expected_farm) THEN
    RAISE EXCEPTION 'Assigned Worker belongs to a different Farm';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_candidate_worker_farm BEFORE INSERT OR UPDATE
  ON run_candidate_worker FOR EACH ROW EXECUTE FUNCTION check_worker_farm();
CREATE TRIGGER tr_assignment_worker_farm BEFORE INSERT OR UPDATE
  ON assignment_worker FOR EACH ROW EXECUTE FUNCTION check_worker_farm();

CREATE FUNCTION check_resource_farm() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE owner_farm uuid; resource_farm uuid;
BEGIN
  IF TG_TABLE_NAME LIKE 'template_%' THEN
    SELECT farm_id INTO owner_farm FROM task_template WHERE id = NEW.template_id;
  ELSIF TG_TABLE_NAME LIKE 'proposal_%' THEN
    SELECT z.farm_id INTO owner_farm FROM task_proposal p
    JOIN crop_cycle c ON c.id = p.cycle_id JOIN zone z ON z.id = c.zone_id
    WHERE p.id = NEW.proposal_id;
  ELSE
    SELECT p.farm_id INTO owner_farm FROM assignment a
    JOIN plan_version p ON p.id = a.plan_version_id
    WHERE a.id = NEW.assignment_id;
  END IF;
  IF TG_TABLE_NAME IN ('template_material','proposal_material','assignment_material') THEN
    SELECT farm_id INTO resource_farm FROM material WHERE id = NEW.material_id;
  ELSIF TG_TABLE_NAME IN ('template_equipment','proposal_equipment','assignment_equipment') THEN
    SELECT farm_id INTO resource_farm FROM equipment WHERE id = NEW.equipment_id;
  ELSE
    SELECT farm_id INTO resource_farm FROM water_source WHERE id = NEW.source_id;
  END IF;
  IF owner_farm IS NULL OR resource_farm IS DISTINCT FROM owner_farm THEN
    RAISE EXCEPTION 'Resource must belong to the same Farm as its owner';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tr_template_material_farm BEFORE INSERT OR UPDATE ON template_material
  FOR EACH ROW EXECUTE FUNCTION check_resource_farm();
CREATE TRIGGER tr_template_equipment_farm BEFORE INSERT OR UPDATE ON template_equipment
  FOR EACH ROW EXECUTE FUNCTION check_resource_farm();
CREATE TRIGGER tr_proposal_material_farm BEFORE INSERT OR UPDATE ON proposal_material
  FOR EACH ROW EXECUTE FUNCTION check_resource_farm();
CREATE TRIGGER tr_proposal_equipment_farm BEFORE INSERT OR UPDATE ON proposal_equipment
  FOR EACH ROW EXECUTE FUNCTION check_resource_farm();
CREATE TRIGGER tr_assignment_material_farm BEFORE INSERT OR UPDATE ON assignment_material
  FOR EACH ROW EXECUTE FUNCTION check_resource_farm();
CREATE TRIGGER tr_assignment_equipment_farm BEFORE INSERT OR UPDATE ON assignment_equipment
  FOR EACH ROW EXECUTE FUNCTION check_resource_farm();
CREATE TRIGGER tr_assignment_water_farm BEFORE INSERT OR UPDATE ON assignment_water
  FOR EACH ROW EXECUTE FUNCTION check_resource_farm();

-- Aggregate balance: movement rows alone change stock; reservations never do.
CREATE VIEW material_balance AS
SELECT m.id AS material_id, m.farm_id,
       COALESCE(sum(im.quantity_delta), 0)::numeric(14,3) AS quantity_balance
FROM material m LEFT JOIN inventory_movement im ON im.material_id = m.id
GROUP BY m.id, m.farm_id;
CREATE VIEW water_balance AS
SELECT w.id AS source_id, w.farm_id,
       COALESCE(sum(wm.quantity_delta), 0)::numeric(14,3) AS quantity_balance
FROM water_source w LEFT JOIN water_movement wm ON wm.source_id = w.id
GROUP BY w.id, w.farm_id;
CREATE VIEW material_availability AS
SELECT b.material_id, b.farm_id, b.quantity_balance,
       COALESCE(sum(am.quantity_reserved) FILTER
         (WHERE a.allocation_status = 'ACTIVE'
            AND t.status IN ('SCHEDULED','IN_PROGRESS')), 0)::numeric(14,3)
         AS quantity_reserved,
       (b.quantity_balance - COALESCE(sum(am.quantity_reserved) FILTER
         (WHERE a.allocation_status = 'ACTIVE'
            AND t.status IN ('SCHEDULED','IN_PROGRESS')), 0))::numeric(14,3)
         AS quantity_available
FROM material_balance b
LEFT JOIN assignment_material am ON am.material_id = b.material_id
LEFT JOIN assignment a ON a.id = am.assignment_id
LEFT JOIN task t ON t.id = a.task_id
GROUP BY b.material_id, b.farm_id, b.quantity_balance;
CREATE VIEW water_availability AS
SELECT b.source_id, b.farm_id, b.quantity_balance,
       COALESCE(sum(aw.quantity_reserved) FILTER
         (WHERE a.allocation_status = 'ACTIVE'
            AND t.status IN ('SCHEDULED','IN_PROGRESS')), 0)::numeric(14,3)
         AS quantity_reserved,
       (b.quantity_balance - COALESCE(sum(aw.quantity_reserved) FILTER
         (WHERE a.allocation_status = 'ACTIVE'
            AND t.status IN ('SCHEDULED','IN_PROGRESS')), 0))::numeric(14,3)
         AS quantity_available
FROM water_balance b
LEFT JOIN assignment_water aw ON aw.source_id = b.source_id
LEFT JOIN assignment a ON a.id = aw.assignment_id
LEFT JOIN task t ON t.id = a.task_id
GROUP BY b.source_id, b.farm_id, b.quantity_balance;

-- Approval transaction requirements (service layer, not a claim of DB enforcement):
-- 1. Lock Farm/day, selected proposals, workers and stock; re-evaluate validity.
-- 2. Mark previous plan SUPERSEDED and its future assignments SUPERSEDED.
-- 3. APPROVE new plan, create Task/Assignment/member/resource rows, reserve stock.
-- 4. Verify every selected candidate's selected workers = required worker_count,
--    belong to Farm, are available and checked in when required; pinned IDs match.
-- 5. Verify same-Farm references, bundle membership/currentness, non-overlap,
--    resource capacities, nonnegative balances, and proposal source action_key.
-- 6. Commit; enqueue notifications only after commit (outbox is an optional
--    delivery reliability improvement, not represented in the report EER).
-- JSONB structures and version immutability after activation require service
-- validation; fields are deliberately not cast into extra generic tables.

COMMIT;
