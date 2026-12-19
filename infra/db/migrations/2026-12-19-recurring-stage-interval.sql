-- Stage-triggered work has no time anchor or numeric repeat interval.
-- Existing stage rows, including any placeholder values, remain readable.
ALTER TABLE recurring_rule_version
  ALTER COLUMN anchor_date DROP NOT NULL,
  ALTER COLUMN repeat_interval DROP NOT NULL;

ALTER TABLE recurring_rule_version
  ADD CONSTRAINT ck_recurring_time_fields
  CHECK (repeat_unit = 'STAGE' OR
         (anchor_date IS NOT NULL AND repeat_interval IS NOT NULL));
