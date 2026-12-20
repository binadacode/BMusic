-- ViMusic Blend schema for Supabase Postgres
-- Run this in Supabase SQL Editor (or via `supabase db push`).

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS public.blend_rooms (
    code TEXT PRIMARY KEY,
    name TEXT NOT NULL CHECK (char_length(trim(name)) BETWEEN 1 AND 80),
    host_name TEXT NOT NULL DEFAULT 'Host' CHECK (char_length(trim(host_name)) BETWEEN 1 AND 40),
    host_secret TEXT NOT NULL,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.blend_submissions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_code TEXT NOT NULL REFERENCES public.blend_rooms(code) ON DELETE CASCADE,
    contributor_name TEXT NOT NULL CHECK (char_length(trim(contributor_name)) BETWEEN 1 AND 40),
    source TEXT NOT NULL CHECK (source IN ('spotify', 'youtube')),
    playlist_id TEXT NOT NULL,
    playlist_url TEXT NOT NULL,
    title TEXT NOT NULL,
    thumbnail_url TEXT,
    track_count INTEGER NOT NULL DEFAULT 0 CHECK (track_count >= 0),
    truncated BOOLEAN NOT NULL DEFAULT FALSE,
    tracks JSONB NOT NULL DEFAULT '[]'::jsonb,
    edit_token TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT blend_submissions_unique_playlist UNIQUE (room_code, source, playlist_id)
);

-- Index FK + ordering column for fast room fetches
CREATE INDEX IF NOT EXISTS idx_blend_submissions_room_created
    ON public.blend_submissions (room_code, created_at ASC);

-- Keep updated_at current on updates
CREATE OR REPLACE FUNCTION public.set_blend_updated_at()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_blend_submissions_updated_at ON public.blend_submissions;
CREATE TRIGGER trg_blend_submissions_updated_at
    BEFORE UPDATE ON public.blend_submissions
    FOR EACH ROW
    EXECUTE FUNCTION public.set_blend_updated_at();

-- Enable RLS with deny-all default for anon/authenticated roles.
-- All reads and writes go through the serverless API using service_role,
-- ensuring host_secret and edit_token are never exposed directly.
ALTER TABLE public.blend_rooms ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.blend_submissions ENABLE ROW LEVEL SECURITY;
