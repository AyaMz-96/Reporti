-- Replies and anonymous comments on public reports.
-- Run once in the Supabase SQL Editor after report_public_comments.sql (safe to run again).
ALTER TABLE public.report_public_comments
    ALTER COLUMN author_id DROP NOT NULL;

ALTER TABLE public.report_public_comments
    ADD COLUMN IF NOT EXISTS parent_comment_id bigint
    REFERENCES public.report_public_comments(id) ON DELETE CASCADE;
