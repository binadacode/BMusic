# ViMusic Blend Web Companion

Lightweight shareable web app + serverless API for **ViMusic Blend** playlists. Friends open your blend link in any browser, paste a **Spotify** (Public) or **YouTube / YouTube Music** (Public or Unlisted) playlist link, and ViMusic syncs and mixes everyone's music together.

## Local Development (Zero Setup)

```powershell
cd blend-web
node server.mjs
```

Runs at `http://localhost:3000` using a local `.data/blends.json` store.

## Deploy to Supabase + Vercel (Free Tier)

1. **Create Supabase tables**
   Open your Supabase project → **SQL Editor** → paste and run [`supabase/schema.sql`](./supabase/schema.sql).

2. **Deploy to Vercel**
   ```powershell
   cd blend-web
   vercel
   ```
   Add two environment variables in Vercel (`vercel env add`):
   - `SUPABASE_URL` — Project URL (`https://<ref>.supabase.co`)
   - `SUPABASE_SERVICE_ROLE_KEY` — Service Role key (kept server-side only)

   Then deploy production:
   ```powershell
   vercel --prod
   ```

3. **Connect ViMusic**
   In ViMusic → **Settings → Other → Blend server URL**, paste your deployed Vercel URL (e.g. `https://vimusic-blend.vercel.app`).
