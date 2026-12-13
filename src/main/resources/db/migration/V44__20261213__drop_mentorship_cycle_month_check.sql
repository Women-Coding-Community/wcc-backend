-- Drop the February-November check added in V40. Request validation already
-- rejects other months for new cycles, and the NOT VALID check still ran on
-- every UPDATE, so changing an existing January or December cycle failed.
ALTER TABLE mentorship_cycles
    DROP CONSTRAINT IF EXISTS valid_cycle_month;
