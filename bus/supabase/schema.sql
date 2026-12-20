-- Supabase → SQL Editor'ga to'liq qo'yib, Run bosing.

create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  username text unique not null,
  role text not null default 'passenger' check (role in ('passenger','driver','admin')),
  bus_number text not null default '',
  created_at timestamptz not null default now()
);
create table public.routes (
  id bigint generated always as identity primary key,
  name text not null,
  stops jsonb not null check (jsonb_typeof(stops) = 'array' and jsonb_array_length(stops) >= 2),
  created_at timestamptz not null default now()
);
create table public.bus_positions (
  driver_id uuid primary key references public.profiles(id) on delete cascade,
  bus_number text not null default '',
  route_id bigint references public.routes(id) on delete cascade,
  lat double precision not null check (lat between -90 and 90),
  lon double precision not null check (lon between -180 and 180),
  speed integer not null default 0 check (speed between 0 and 150),
  heading double precision not null default 0,
  updated_at timestamptz not null default now()
);
create table public.waiting (
  passenger_id uuid primary key references public.profiles(id) on delete cascade,
  route_id bigint references public.routes(id) on delete cascade,
  lat double precision not null check (lat between -90 and 90),
  lon double precision not null check (lon between -180 and 180),
  updated_at timestamptz not null default now()
);

-- Yangi foydalanuvchi har doim "passenger" bo'lib ochiladi (rolni faqat admin/server o'zgartira oladi)
create function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into public.profiles (id, username)
  values (new.id, lower(coalesce(new.raw_user_meta_data->>'username', split_part(new.email, '@', 1))));
  return new;
end $$;
create trigger on_auth_user_created after insert on auth.users
  for each row execute function public.handle_new_user();

create function public.my_role() returns text
language sql stable security definer set search_path = public as $$
  select role from public.profiles where id = auth.uid()
$$;

-- Ruxsatlar (RLS)
alter table public.profiles      enable row level security;
alter table public.routes        enable row level security;
alter table public.bus_positions enable row level security;
alter table public.waiting       enable row level security;

create policy "profil: o'zini yoki admin hammasini ko'radi" on public.profiles
  for select to authenticated using (id = auth.uid() or public.my_role() = 'admin');

create policy "marshrut: hamma ko'radi" on public.routes
  for select to authenticated using (true);
create policy "marshrut: faqat admin yozadi" on public.routes
  for all to authenticated using (public.my_role() = 'admin') with check (public.my_role() = 'admin');

create policy "avtobus: hamma ko'radi" on public.bus_positions
  for select to authenticated using (true);
create policy "avtobus: haydovchi faqat o'zinikini yozadi" on public.bus_positions
  for all to authenticated
  using (driver_id = auth.uid() and public.my_role() = 'driver')
  with check (driver_id = auth.uid() and public.my_role() = 'driver'
              and bus_number = (select p.bus_number from public.profiles p where p.id = auth.uid()));

create policy "kutish: haydovchi va admin ko'radi (ismsiz, faqat joy)" on public.waiting
  for select to authenticated using (public.my_role() in ('driver','admin') or passenger_id = auth.uid());
create policy "kutish: yo'lovchi faqat o'zinikini yozadi" on public.waiting
  for all to authenticated
  using (passenger_id = auth.uid() and public.my_role() = 'passenger')
  with check (passenger_id = auth.uid() and public.my_role() = 'passenger');

grant usage on schema public to authenticated, service_role;
grant select, insert, update, delete on public.profiles, public.routes, public.bus_positions, public.waiting to authenticated;
grant all on public.profiles, public.routes, public.bus_positions, public.waiting to service_role;

-- Birinchi admin: ilovada "admin" nomi bilan ro'yxatdan o'ting, keyin shuni ishga tushiring:
-- update public.profiles set role = 'admin' where username = 'admin';
