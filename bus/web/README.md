# BusTracker Web / PWA

Static responsive web client for the existing Supabase project.

## Local preview
Serve this directory over HTTP (not file://), for example:
`python -m http.server 8080`, then open `http://localhost:8080`.

## Deploy
Publish the contents of `bus/web` as the site root on any HTTPS static host (Netlify, Vercel, Cloudflare Pages). The PWA service worker requires HTTPS (localhost is also allowed).

## Important
- Uses only the Supabase publishable key; never put a service-role key in browser code.
- Existing RLS policies must permit the signed-in user's intended operations.
- The driver GPS stream requires the page to remain open and foregrounded; mobile browsers may suspend GPS in the background.
- Map tiles are provided by OpenStreetMap. Follow its tile usage policy for production traffic.
- This first web client covers sign-in/sign-up, passenger waiting location, driver GPS publishing, live bus/passenger map, and basic admin route creation/listing. It does not yet recreate every Android admin action or provide background GPS tracking.
