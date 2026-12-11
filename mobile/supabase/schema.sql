-- =====================================================================
-- WiFiSENSE — skema Supabase terbaru
-- CATATAN: Skema ini SUDAH diterapkan di proyek Supabase yang baru.
-- Jangan jalankan ulang secara sembarangan tanpa mengecek state produksi.
-- =====================================================================

create table if not exists public.deteksi (
  id bigint generated always as identity primary key,
  created_at timestamptz not null default now(),
  device_id text not null,
  occupied boolean not null,
  jumlah_orang integer check (jumlah_orang between 0 and 3),
  confidence double precision check (confidence between 0 and 100),
  rssi integer,
  rate_hz double precision check (rate_hz >= 0),
  signal_status text not null default 'ok' check (signal_status in ('ok', 'gap', 'offline')),
  model_version text not null,
  mode text not null check (mode in ('replay', 'live', 'synthetic'))
);
create index if not exists deteksi_created_at_idx on public.deteksi (created_at desc);
create index if not exists deteksi_device_created_idx on public.deteksi (device_id, created_at desc);
alter table public.deteksi enable row level security;
drop policy if exists "anon dan authenticated boleh membaca deteksi" on public.deteksi;
create policy "anon dan authenticated boleh membaca deteksi" on public.deteksi for select to anon, authenticated using (true);
revoke insert, update, delete, truncate, references, trigger on public.deteksi from anon, authenticated;
grant select on public.deteksi to anon, authenticated;
grant select, insert, update, delete on public.deteksi to service_role;
do $$ begin
  if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'deteksi') then
    alter publication supabase_realtime add table public.deteksi;
  end if;
end $$;
