-- ViMusic Blend schema for Supabase Postgres
-- Run this in Supabase SQL Editor (or via `supabase db push`).

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS public.blend_rooms (
    code TEXT PRIMARY KEY,
    name TEXT NOT NULL CHECK (char_length(trim(name)) BETWEEN 1 AND 80),
    host_name TEXT NOT NULL DEFAULT 'Host' CHECK (char_length(trim(host_name)) BETWEEN 1 AND 40),
    host_secret TEXT NOT NULL,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    now_playing JSONB,
    now_playing_updated_at TIMESTAMPTZ,
    last_synced_at TIMESTAMPTZ,
    synced_people_count INTEGER CHECK (synced_people_count IS NULL OR synced_people_count >= 0),
    skip_command_track_id TEXT,
    skip_command_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Idempotent column additions for existing deployments
ALTER TABLE public.blend_rooms ADD COLUMN IF NOT EXISTS now_playing JSONB;
ALTER TABLE public.blend_rooms ADD COLUMN IF NOT EXISTS now_playing_updated_at TIMESTAMPTZ;
ALTER TABLE public.blend_rooms ADD COLUMN IF NOT EXISTS last_synced_at TIMESTAMPTZ;
ALTER TABLE public.blend_rooms ADD COLUMN IF NOT EXISTS synced_people_count INTEGER;
ALTER TABLE public.blend_rooms ADD COLUMN IF NOT EXISTS skip_command_track_id TEXT;
ALTER TABLE public.blend_rooms ADD COLUMN IF NOT EXISTS skip_command_at TIMESTAMPTZ;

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
    client_id TEXT,
    edit_token TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT blend_submissions_unique_playlist UNIQUE (room_code, source, playlist_id)
);

-- Idempotent column + 1-playlist-per-guest unique index for existing deployments
ALTER TABLE public.blend_submissions ADD COLUMN IF NOT EXISTS client_id TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS idx_blend_submissions_room_client
    ON public.blend_submissions (room_code, client_id)
    WHERE client_id IS NOT NULL;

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

CREATE TABLE IF NOT EXISTS public.blend_members (
    room_code TEXT NOT NULL REFERENCES public.blend_rooms(code) ON DELETE CASCADE,
    client_id TEXT NOT NULL CHECK (char_length(trim(client_id)) BETWEEN 4 AND 64),
    display_name TEXT NOT NULL CHECK (char_length(trim(display_name)) BETWEEN 1 AND 24),
    is_host BOOLEAN NOT NULL DEFAULT FALSE,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (room_code, client_id)
);

CREATE INDEX IF NOT EXISTS idx_blend_members_room_seen
    ON public.blend_members (room_code, last_seen_at DESC);

DROP TRIGGER IF EXISTS trg_blend_members_updated_at ON public.blend_members;
CREATE TRIGGER trg_blend_members_updated_at
    BEFORE UPDATE ON public.blend_members
    FOR EACH ROW
    EXECUTE FUNCTION public.set_blend_updated_at();

CREATE TABLE IF NOT EXISTS public.blend_votes (
    room_code TEXT NOT NULL REFERENCES public.blend_rooms(code) ON DELETE CASCADE,
    client_id TEXT NOT NULL CHECK (char_length(trim(client_id)) BETWEEN 4 AND 64),
    track_key TEXT NOT NULL CHECK (char_length(trim(track_key)) BETWEEN 1 AND 160),
    vote TEXT NOT NULL CHECK (vote IN ('skip')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (room_code, client_id)
);

CREATE INDEX IF NOT EXISTS idx_blend_votes_room_track
    ON public.blend_votes (room_code, track_key);

DROP TRIGGER IF EXISTS trg_blend_votes_updated_at ON public.blend_votes;
CREATE TRIGGER trg_blend_votes_updated_at
    BEFORE UPDATE ON public.blend_votes
    FOR EACH ROW
    EXECUTE FUNCTION public.set_blend_updated_at();

-- Enable RLS with deny-all default for anon/authenticated roles.
-- All reads and writes go through the serverless API using service_role,
-- ensuring host_secret and edit_token are never exposed directly.
ALTER TABLE public.blend_rooms ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.blend_submissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.blend_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.blend_votes ENABLE ROW LEVEL SECURITY;
