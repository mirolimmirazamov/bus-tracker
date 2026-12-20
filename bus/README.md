# Avtobus kuzatuvchi (Supabase + Android)

Rollar: **yo'lovchi** (o'zi ro'yxatdan o'tadi), **haydovchi** (faqat admin yaratadi), **admin**.
Xarita: butun dunyo, sputnik/ko'cha. Backend: **Supabase** (server yuritish shart emas).

## Sozlash (bir marta)
1. supabase.com → **New project**.
2. **Authentication → Sign In / Providers → Email** → **Confirm email** ni **o'chiring**.
3. **SQL Editor** → `supabase/schema.sql` ichidagini to'liq qo'yib **Run**.
4. **Edge Functions → Deploy a new function → Via Editor** → nomi `admin-users` → `supabase/functions/admin-users/index.ts` ichidagini qo'yib **Deploy** (Verify JWT yoqilgan holda qoladi).
5. **Project Settings → API**: **Project URL** va **anon / publishable key** ni
   `android/app/src/main/java/uz/bus/tracker/Config.kt` ga yozing. (`service_role` kalitini hech qayerga yozmang!)
6. GitHub'ga push qiling → Actions → **BusTracker-APK** ni yuklab, telefonga o'rnating.
7. Ilovada `admin` nomi bilan ro'yxatdan o'ting, so'ng SQL Editor'da:
   `update public.profiles set role = 'admin' where username = 'admin';` → ilovadan chiqib qayta kiring.
8. Admin panelda marshrut va haydovchilarni qo'shing.

## Eslatmalar
- Login faqat lotin harflari, raqam va `. _ -` dan iborat bo'ladi (ichida `login@bus-tracker.app` ko'rinishida saqlanadi).
- Joylashuv 5 soniyada yangilanadi (polling). Keyinroq Supabase Realtime'ga o'tish mumkin.
- Xarita/qidiruv: OpenStreetMap, Esri, Nominatim. Katta yuklamada shartlarini tekshiring.
- `legacy-fastapi-backend/` eski, ixtiyoriy backend. Supabase bilan kerak emas.
