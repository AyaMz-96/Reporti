-- AI features: duplicate-report detection (Gemini) and agent recommendation.
-- Run once in the Supabase SQL Editor. Safe to run again.

-- 1) Duplicate tracking on reports.
--    A report that is merged into / removed as a duplicate of another report is NEVER deleted:
--    it is archived (hidden from the lists) and points to the report that stays.
ALTER TABLE public.reports
    ADD COLUMN IF NOT EXISTS duplicate_of_report_id bigint REFERENCES public.reports(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS duplicate_status text,
    ADD COLUMN IF NOT EXISTS duplicate_confidence numeric(4,3),
    ADD COLUMN IF NOT EXISTS duplicate_reason text,
    ADD COLUMN IF NOT EXISTS duplicate_checked_at timestamptz;

ALTER TABLE public.reports DROP CONSTRAINT IF EXISTS reports_duplicate_status_check;
ALTER TABLE public.reports
    ADD CONSTRAINT reports_duplicate_status_check
    CHECK (duplicate_status IS NULL OR duplicate_status IN ('SUSPECTED', 'MERGED', 'REMOVED', 'DISMISSED'));

CREATE INDEX IF NOT EXISTS reports_duplicate_of_idx
    ON public.reports (duplicate_of_report_id);

CREATE INDEX IF NOT EXISTS reports_duplicate_status_idx
    ON public.reports (duplicate_status)
    WHERE duplicate_status IS NOT NULL;

CREATE INDEX IF NOT EXISTS reports_duplicate_candidates_idx
    ON public.reports (category_id, created_at DESC)
    WHERE archived = false;

-- 2) When a duplicate is merged, its photos/videos move to the report that stays.
--    This column remembers where they came from so a merge can be undone.
ALTER TABLE public.media
    ADD COLUMN IF NOT EXISTS merged_from_report_id bigint;

-- 3) New notification types (DUPLICATE_MERGED, DUPLICATE_REMOVED, DUPLICATE_RESTORED).
--    notifications.type is plain text, so nothing to do - unless inserts fail with a CHECK constraint
--    error. In that case list the constraints and widen the one on "type":
--      SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint
--      WHERE conrelid = 'public.notifications'::regclass AND contype = 'c';
