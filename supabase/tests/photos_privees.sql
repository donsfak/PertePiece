-- Vérifie les règles des photos privées, avec des comptes et des chemins fictifs.
-- Une assertion fausse arrête le script avec une erreur.
\set ON_ERROR_STOP on
\set QUIET on

create schema test;
grant usage on schema test to anon, authenticated;

create function test.connecter(qui text) returns void language sql as $$
  select set_config('request.jwt.claims',
    json_build_object('sub', case qui
      when 'awa' then '11111111-1111-4111-8111-111111111111'
      when 'koffi' then '22222222-2222-4222-8222-222222222222'
      when 'admin' then '99999999-9999-4999-8999-999999999999' end)::text, true)
$$;

-- Réussit seulement si la requête est refusée pour manque de droits (42501)
create function test.refuse(cas text, requete text) returns void language plpgsql as $$
begin
  begin
    execute requete;
  exception when insufficient_privilege then
    raise notice 'ok - %', cas;
    return;
  end;
  raise exception 'ECHEC - % : la requête a été acceptée', cas;
end;
$$;

-- Vérifie le nombre de lignes touchées ou lues
create function test.lignes(cas text, attendu int, requete text) returns void language plpgsql as $$
declare
  n int;
begin
  execute requete;
  get diagnostics n = row_count;
  if n <> attendu then
    raise exception 'ECHEC - % : % ligne(s) au lieu de %', cas, n, attendu;
  end if;
  raise notice 'ok - %', cas;
end;
$$;

insert into auth.users (id) values
  ('11111111-1111-4111-8111-111111111111'),
  ('22222222-2222-4222-8222-222222222222'),
  ('99999999-9999-4999-8999-999999999999');
insert into public.profiles (id, full_name, role) values
  ('11111111-1111-4111-8111-111111111111', 'Awa Fictive', 'CITOYEN'),
  ('22222222-2222-4222-8222-222222222222', 'Koffi Fictif', 'CITOYEN'),
  ('99999999-9999-4999-8999-999999999999', 'Admin Fictif', 'ADMIN');

\set awa '''11111111-1111-4111-8111-111111111111'''
\set photo_awa '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.jpg'
\set photo_koffi '22222222-2222-4222-8222-222222222222/bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb.jpg'

-- Une ancienne photo, à la racine du bucket
insert into storage.objects (bucket_id, name) values ('declarations', 'img-1700000000000.jpg');

-- === Bucket ===
select test.lignes('le bucket est privé, limité à 5 Mo, en JPEG, PNG et WebP seulement', 1, $$
  select 1 from storage.buckets where id = 'declarations' and not public
    and file_size_limit = 5242880
    and allowed_mime_types = array['image/jpeg', 'image/png', 'image/webp'] $$);

-- === Envoi ===
begin;
set local role authenticated;
select test.connecter('awa');
select test.lignes('un citoyen envoie dans son dossier', 1,
  $$ insert into storage.objects (bucket_id, name) values ('declarations', '$$ || :'photo_awa' || $$') $$);
select test.refuse('un citoyen n''envoie pas dans le dossier d''un autre',
  $$ insert into storage.objects (bucket_id, name) values ('declarations', '$$ || :'photo_koffi' || $$') $$);
select test.refuse('un citoyen n''envoie pas à la racine',
  $$ insert into storage.objects (bucket_id, name) values ('declarations', 'img-1.jpg') $$);
select test.refuse('un SVG est refusé dans son propre dossier',
  $$ insert into storage.objects (bucket_id, name) values ('declarations',
     '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaab.svg') $$);
select test.refuse('un sous-dossier est refusé',
  $$ insert into storage.objects (bucket_id, name) values ('declarations',
     '11111111-1111-4111-8111-111111111111/x/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaab.jpg') $$);
commit;

begin;
set local role anon;
select test.refuse('un visiteur non connecté n''envoie rien',
  $$ insert into storage.objects (bucket_id, name) values ('declarations',
     '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaab.jpg') $$);
select test.lignes('un visiteur non connecté ne voit aucune photo', 0, 'select * from storage.objects');
commit;

begin;
set local role authenticated;
select test.connecter('koffi');
select test.lignes('koffi envoie dans son dossier', 1,
  $$ insert into storage.objects (bucket_id, name) values ('declarations', '$$ || :'photo_koffi' || $$') $$);

-- === Lecture, remplacement, suppression entre citoyens ===
select test.lignes('un citoyen ne voit que ses photos', 1, 'select * from storage.objects');
select test.lignes('un citoyen ne lit pas la photo d''un autre', 0,
  $$ select * from storage.objects where name = '$$ || :'photo_awa' || $$' $$);
select test.lignes('un citoyen ne supprime pas la photo d''un autre', 0,
  $$ delete from storage.objects where name = '$$ || :'photo_awa' || $$' $$);
select test.lignes('un citoyen ne remplace pas la photo d''un autre', 0,
  $$ update storage.objects set bucket_id = bucket_id where name = '$$ || :'photo_awa' || $$' $$);
select test.lignes('un citoyen ne déplace pas sa photo', 0,
  $$ update storage.objects set name = 'ailleurs.jpg' where name = '$$ || :'photo_koffi' || $$' $$);

-- === Déclaration liée à une photo ===
select test.refuse('créer une déclaration avec la photo d''un autre', $$
  insert into public.declarations (user_id, document_type_id, incident_date, incident_location, image_url)
  values ('22222222-2222-4222-8222-222222222222', 1, '2026-01-05', 'Cocody', '$$ || :'photo_awa' || $$') $$);
select test.refuse('créer une déclaration avec une adresse web', $$
  insert into public.declarations (user_id, document_type_id, incident_date, incident_location, image_url)
  values ('22222222-2222-4222-8222-222222222222', 1, '2026-01-05', 'Cocody', 'https://exemple.invalid/x.jpg') $$);
select test.lignes('créer une déclaration sans photo', 1, $$
  insert into public.declarations (user_id, document_type_id, incident_date, incident_location)
  values ('22222222-2222-4222-8222-222222222222', 1, '2026-01-05', 'Cocody') $$);
select test.refuse('modifier sa déclaration vers la photo d''un autre',
  $$ update public.declarations set image_url = '$$ || :'photo_awa' || $$' $$);
select test.lignes('modifier sa déclaration vers sa propre photo', 1,
  $$ update public.declarations set image_url = '$$ || :'photo_koffi' || $$' $$);
commit;

-- === Une déclaration d'avant la migration, avec son ancienne adresse web ===
alter table public.declarations disable trigger verifier_photo_declaration;
insert into public.declarations (user_id, document_type_id, incident_date, incident_location, image_url)
values (:awa, 1, '2026-01-05', 'Ancienne', 'https://exemple.invalid/img-1700000000000.jpg');
alter table public.declarations enable trigger verifier_photo_declaration;
begin;
set local role authenticated;
select test.connecter('awa');
select test.lignes('changer le statut d''une ancienne déclaration reste possible', 1,
  $$ update public.declarations set status = 'RETROUVE' where incident_location = 'Ancienne' $$);
select test.lignes('remplacer l''ancienne adresse par un chemin', 1,
  $$ update public.declarations set image_url = '$$ || :'photo_awa' || $$' where incident_location = 'Ancienne' $$);

-- === Suppression par le propriétaire ===
select test.lignes('le propriétaire supprime sa photo', 1,
  $$ delete from storage.objects where name = '$$ || :'photo_awa' || $$' $$);
select test.lignes('le propriétaire supprime sa déclaration', 1, 'delete from public.declarations');
commit;
select test.lignes('l''archive existe, sans le chemin de la photo', 1, $$
  select 1 from public.archives_declarations
  where incident_location = 'Ancienne' and status = 'RETROUVE' and image_url is null $$);

-- === Admin ===
begin;
set local role authenticated;
select test.connecter('admin');
select test.lignes('l''admin voit toutes les photos, anciennes comprises', 2, 'select * from storage.objects');
select test.refuse('l''admin ne relie pas une déclaration à la photo d''un autre',
  $$ update public.declarations set image_url = '$$ || :'photo_awa' || $$' $$);
select test.lignes('l''admin supprime la photo d''un citoyen', 1,
  $$ delete from storage.objects where name = '$$ || :'photo_koffi' || $$' $$);
select public.delete_user_account('22222222-2222-4222-8222-222222222222');
commit;
select test.lignes('le compte supprimé ne laisse ni déclaration ni archive', 0, $$
  select 1 from public.declarations where user_id = '22222222-2222-4222-8222-222222222222'
  union all
  select 1 from public.archives_declarations where original_user_id = '22222222-2222-4222-8222-222222222222' $$);

\echo 'Tous les tests de la base sont passés.'
