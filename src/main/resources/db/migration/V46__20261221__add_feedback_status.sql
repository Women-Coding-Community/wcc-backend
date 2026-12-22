-- Add explicit three-state moderation status to feedback so entries can be
-- marked NOT_PUBLISHED (reviewed, excluded from public website, kept without deleting).
ALTER TABLE feedback
    ADD COLUMN IF NOT EXISTS status VARCHAR(32) NOT NULL DEFAULT 'PENDING';

UPDATE feedback
SET status = 'APPROVED'
WHERE is_approved IS TRUE
  AND status = 'PENDING';

ALTER TABLE feedback
    DROP CONSTRAINT IF EXISTS feedback_status_check;

ALTER TABLE feedback
    ADD CONSTRAINT feedback_status_check
        CHECK (
            status IN ('PENDING', 'APPROVED', 'NOT_PUBLISHED')
            AND ((status = 'APPROVED') = is_approved)
        );

CREATE INDEX IF NOT EXISTS idx_feedback_status ON feedback (status);
