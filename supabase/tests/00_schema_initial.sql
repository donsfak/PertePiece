-- Copie du schéma Supabase AVANT les migrations du dépôt, pour un PostgreSQL jetable.
-- Tables, types, règles et trigger d'archivage : relevés dans le projet le 2026-12-28.
-- `auth` et `storage` appartiennent à Supabase : ce sont ici des équivalents réduits
-- à ce que les règles utilisent.

create role anon nologin;
create role authenticated nologin;

create schema auth;
create table auth.users (
  id uuid primary key,
  raw_user_meta_data jsonb default '{}'
);
create function auth.uid() returns uuid language sql stable as $$
  select (nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'sub')::uuid
$$;

create schema storage;
create table storage.buckets (
  id text primary key,
  name text not null,
  public boolean default false,
  file_size_limit bigint,
  allowed_mime_types text[]
);
create table storage.objects (
  id uuid primary key default gen_random_uuid(),
  bucket_id text references storage.buckets (id),
  name text,
  unique (bucket_id, name)
);
create function storage.foldername(name text) returns text[] language sql immutable as $$
  select (string_to_array(name, '/'))[1 : cardinality(string_to_array(name, '/')) - 1]
$$;
alter table storage.objects enable row level security;
insert into storage.buckets (id, name) values ('declarations', 'declarations');
create policy "Upload General phddfd_1" on storage.objects
  for insert with check (bucket_id = 'declarations');

create type public.user_role as enum ('CITOYEN', 'ADMIN');
create type public.declaration_status as enum
  ('EN_ATTENTE', 'EN_TRAITEMENT', 'VALIDEE', 'REJETEE', 'RETROUVE');

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  full_name text not null,
  phone_number text,
  role public.user_role default 'CITOYEN',
  created_at timestamptz default timezone('utc', now())
);
create table public.document_types (
  id bigint primary key,
  label text not null unique,
  required_documents text[],
  price numeric default 0.00
);
create table public.declarations (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles (id) on delete cascade,
  document_type_id bigint not null references public.document_types (id),
  incident_date date not null,
  incident_location text not null,
  description text,
  image_url text,
  status public.declaration_status default 'EN_ATTENTE',
  admin_comment text,
  created_at timestamptz default timezone('utc', now()),
  updated_at timestamptz default timezone('utc', now())
);
create table public.archives_declarations (
  id uuid primary key default gen_random_uuid(),
  deleted_at timestamptz default timezone('utc', now()),
  deleted_by uuid,
  original_id uuid,
  original_user_id uuid,
  document_type_id bigint,
  incident_date date,
  incident_location text,
  description text,
  image_url text,
  status text
);

alter table public.profiles enable row level security;
alter table public.document_types enable row level security;
alter table public.declarations enable row level security;
alter table public.archives_declarations enable row level security;

create policy "Lecture Profils Public" on public.profiles for select using (true);
create policy "Modification Profil Perso" on public.profiles for update using (auth.uid() = id);
create policy "Lecture types de documents" on public.document_types for select using (true);
create policy "Lecture Declarations" on public.declarations for select using (
  auth.uid() = user_id
  or (select role from public.profiles where id = auth.uid()) = 'ADMIN'
);
create policy "Creation Declarations" on public.declarations
  for insert with check (auth.uid() = user_id);
create policy "Update Declarations" on public.declarations for update using (
  (select role from public.profiles where id = auth.uid()) = 'ADMIN'
  or auth.uid() = user_id
) with check (
  (select role from public.profiles where id = auth.uid()) = 'ADMIN'
  or (auth.uid() = user_id and status in ('EN_ATTENTE', 'RETROUVE'))
);
create policy "Suppression Declarations" on public.declarations
  for delete to authenticated using (
    auth.uid() = user_id
    or (select role from public.profiles where id = auth.uid()) = 'ADMIN'
  );
create policy "Admins voient les archives" on public.archives_declarations
  for select using ((select role from public.profiles where id = auth.uid()) = 'ADMIN');

-- Archivage à la suppression : code réel, relevé dans Supabase le 2026-12-28.
-- Il copie toute la ligne, chemin de photo compris.
create function public.archive_declaration_before_delete() returns trigger
language plpgsql security definer as $$
begin
  insert into public.archives_declarations (
    deleted_by, original_id, original_user_id, document_type_id,
    incident_date, incident_location, description, image_url, status
  ) values (
    auth.uid(), old.id, old.user_id, old.document_type_id,
    old.incident_date, old.incident_location, old.description, old.image_url, old.status::text
  );
  return old;
end;
$$;
create trigger on_declaration_delete before delete on public.declarations
  for each row execute function public.archive_declaration_before_delete();

-- Droits donnés par défaut par Supabase : seul le RLS protège les lignes
grant usage on schema public, auth, storage to anon, authenticated;
grant all on all tables in schema public, storage to anon, authenticated;
revoke update on public.profiles from anon, authenticated;
grant update (full_name) on public.profiles to authenticated;

insert into public.document_types (id, label) values (1, 'CNI');
