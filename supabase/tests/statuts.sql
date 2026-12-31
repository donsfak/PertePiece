-- Vérifie qui peut changer quoi dans une déclaration, selon son statut.
-- Une assertion fausse arrête le script avec une erreur.
\set ON_ERROR_STOP on
\set QUIET on

-- Le compte de koffi est supprimé par photos_privees.sql : on repart de zéro
delete from public.declarations;
delete from storage.objects;
insert into auth.users (id) values ('22222222-2222-4222-8222-222222222222') on conflict do nothing;
insert into public.profiles (id, full_name) values
  ('22222222-2222-4222-8222-222222222222', 'Koffi Fictif') on conflict do nothing;

-- Une déclaration d'awa par statut, avec sa photo. Le lieu porte le nom du statut.
insert into storage.objects (bucket_id, name)
select 'declarations', '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-00000000000' || n || '.jpg'
from generate_series(1, 6) n; -- La sixième n'est liée à aucune déclaration
insert into public.declarations
  (user_id, document_type_id, incident_date, incident_location, image_url, status, admin_comment)
select '11111111-1111-4111-8111-111111111111', 1, '2026-01-05', statut::text,
  '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-00000000000' || n || '.jpg',
  statut, case when statut = 'REJETEE' then 'Photo illisible' end
from unnest(enum_range(null::public.declaration_status)) with ordinality as s (statut, n);

-- Chaque test repart des mêmes lignes : il est annulé après coup.
-- `accepte` : une ligne changée. `refuse` : erreur 42501, sauf code précisé.
create function test.accepte(cas text, requete text) returns void language plpgsql as $$
declare
  n int;
begin
  begin
    execute requete;
    get diagnostics n = row_count;
    raise exception using errcode = 'TT000'; -- Annule la requête
  exception when sqlstate 'TT000' then
    if n <> 1 then
      raise exception 'ECHEC - % : % ligne(s) au lieu de 1', cas, n;
    end if;
    raise notice 'ok - %', cas;
  end;
end;
$$;

-- Essaie les 25 changements de statut et compare avec la liste de ceux qui sont permis.
-- Un motif accompagne chaque rejet : seul le changement lui-même est jugé ici.
create function test.transitions(qui text, permises text[]) returns void language plpgsql as $$
declare
  avant public.declaration_status;
  apres public.declaration_status;
  requete text;
begin
  foreach avant in array enum_range(null::public.declaration_status) loop
    foreach apres in array enum_range(null::public.declaration_status) loop
      continue when avant = apres;
      requete := format('update public.declarations set status = %L%s where incident_location = %L',
        apres, case when apres = 'REJETEE' and qui = 'admin' then ', admin_comment = ''Motif''' else '' end, avant);
      if avant || '>' || apres = any (permises) then
        perform test.accepte(format('%s : %s vers %s', qui, avant, apres), requete);
      else
        perform test.refuse(format('%s : pas de %s vers %s', qui, avant, apres), requete);
      end if;
    end loop;
  end loop;
end;
$$;

-- === Le citoyen ===
begin;
set local role authenticated;
select test.connecter('awa');

select test.transitions('citoyen', array[
  'EN_ATTENTE>RETROUVE', 'EN_TRAITEMENT>RETROUVE', 'VALIDEE>RETROUVE', 'REJETEE>RETROUVE']);

select test.accepte('le citoyen modifie le contenu et la photo en attente', $$
  update public.declarations set document_type_id = 1, incident_date = '2026-01-06', description = 'Taxi',
    image_url = '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-000000000006.jpg'
  where incident_location = 'EN_ATTENTE' $$);
select test.refuse('le citoyen ne modifie plus le contenu : ' || s, format($$
  update public.declarations set description = 'Autre' where incident_location = %L $$, s))
from unnest(array['EN_TRAITEMENT', 'VALIDEE', 'REJETEE', 'RETROUVE']) s;
select test.refuse('le citoyen ne change plus la photo : ' || s, format($$
  update public.declarations set image_url = '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-000000000006.jpg'
  where incident_location = %L $$, s))
from unnest(array['EN_TRAITEMENT', 'VALIDEE', 'REJETEE', 'RETROUVE']) s;
select test.refuse('le citoyen ne retire plus la photo d''une déclaration validée',
  $$ update public.declarations set image_url = null where incident_location = 'VALIDEE' $$);
select test.refuse('marquer retrouvé ne permet pas de modifier le contenu au passage',
  $$ update public.declarations set status = 'RETROUVE', description = 'Autre' where incident_location = 'VALIDEE' $$);

select test.refuse('le citoyen n''écrit pas de motif en attente',
  $$ update public.declarations set admin_comment = 'Validé !' where incident_location = 'EN_ATTENTE' $$);
select test.refuse('le citoyen n''efface pas le motif de son rejet',
  $$ update public.declarations set status = 'RETROUVE', admin_comment = null where incident_location = 'REJETEE' $$);
select test.refuse('le citoyen ne crée pas de déclaration avec un motif', $$
  insert into public.declarations (user_id, document_type_id, incident_date, incident_location, admin_comment)
  values ('11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Cocody', 'Validé !') $$);
select test.refuse('le citoyen ne crée pas de déclaration déjà validée', $$
  insert into public.declarations (user_id, document_type_id, incident_date, incident_location, status)
  values ('11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Cocody', 'VALIDEE') $$);
select test.accepte('le citoyen crée une déclaration en attente', $$
  insert into public.declarations (user_id, document_type_id, incident_date, incident_location, status)
  values ('11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Cocody', 'EN_ATTENTE') $$);
select test.refuse('le citoyen ne donne pas sa déclaration à un autre', $$
  update public.declarations set user_id = '22222222-2222-4222-8222-222222222222', image_url = null
  where incident_location = 'EN_ATTENTE' $$);
select test.refuse('le citoyen ne change pas la date de création',
  $$ update public.declarations set created_at = '2020-01-01' where incident_location = 'EN_ATTENTE' $$);

-- Suppression : la déclaration et sa photo suivent la même règle.
-- Un refus de suppression ne lève pas d'erreur : aucune ligne n'est touchée.
select test.accepte('le citoyen supprime sa photo : ' || s, format($$
  delete from storage.objects where name = (select image_url from public.declarations where incident_location = %L) $$, s))
from unnest(array['EN_ATTENTE', 'RETROUVE']) s;
select test.accepte('le citoyen supprime sa déclaration : ' || s,
  format('delete from public.declarations where incident_location = %L', s))
from unnest(array['EN_ATTENTE', 'RETROUVE']) s;
select test.lignes('le citoyen ne supprime pas sa photo : ' || s, 0, format($$
  delete from storage.objects where name = (select image_url from public.declarations where incident_location = %L) $$, s))
from unnest(array['EN_TRAITEMENT', 'VALIDEE', 'REJETEE']) s;
select test.lignes('le citoyen ne supprime pas sa déclaration : ' || s, 0,
  format('delete from public.declarations where incident_location = %L', s))
from unnest(array['EN_TRAITEMENT', 'VALIDEE', 'REJETEE']) s;
select test.accepte('une photo liée à aucune déclaration reste effaçable',
  $$ delete from storage.objects where name like '%000000000006.jpg' $$);
rollback;

-- === Un nouvel essai d'envoi garde l'identifiant choisi par l'app ===
begin;
set local role authenticated;
select test.connecter('awa');
insert into public.declarations (id, user_id, document_type_id, incident_date, incident_location, image_url)
values ('dddddddd-dddd-4ddd-8ddd-dddddddddddd', '11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Premier essai',
  '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-000000000006.jpg');
select test.refuse('le même identifiant ne crée pas de doublon', $$
  insert into public.declarations (id, user_id, document_type_id, incident_date, incident_location)
  values ('dddddddd-dddd-4ddd-8ddd-dddddddddddd', '11111111-1111-4111-8111-111111111111', 1, '2026-01-06', 'Second essai') $$,
  '23505');
select test.accepte('le nouvel essai remplace le contenu et retire la photo', $$
  update public.declarations set incident_location = 'Second essai', image_url = null
  where id = 'dddddddd-dddd-4ddd-8ddd-dddddddddddd' $$);

-- Pour un autre citoyen, l'identifiant est refusé, et la déclaration reste invisible
select test.connecter('koffi');
select test.refuse('un autre citoyen ne crée pas sous un identifiant déjà pris', $$
  insert into public.declarations (id, user_id, document_type_id, incident_date, incident_location)
  values ('dddddddd-dddd-4ddd-8ddd-dddddddddddd', '22222222-2222-4222-8222-222222222222', 1, '2026-01-05', 'Cocody') $$,
  '23505');
select test.lignes('un autre citoyen ne la voit pas', 0,
  $$ select 1 from public.declarations where id = 'dddddddd-dddd-4ddd-8ddd-dddddddddddd' $$);
select test.lignes('un autre citoyen ne la remplace pas', 0, $$
  update public.declarations set incident_location = 'Volée' where id = 'dddddddd-dddd-4ddd-8ddd-dddddddddddd' $$);
rollback;

-- === Les dates de création viennent de la base ===
begin;
set local role authenticated;
select test.connecter('awa');
insert into public.declarations
  (user_id, document_type_id, incident_date, incident_location, created_at, updated_at)
values ('11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Antidatée', '2020-01-01', '2099-01-01');
insert into public.declarations
  (user_id, document_type_id, incident_date, incident_location, created_at, updated_at)
values ('11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Sans dates', null, null);
-- now() ne change pas pendant une transaction
select test.lignes('la base ignore les dates de création envoyées, fausses ou vides', 2, $$
  select 1 from public.declarations
  where incident_location in ('Antidatée', 'Sans dates') and created_at = now() and updated_at = now() $$);
rollback;
begin;
insert into public.declarations (user_id, document_type_id, incident_date, incident_location, created_at)
values ('11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Reprise', '2020-01-01');
select test.lignes('le SQL Editor garde la date qu''il donne', 1,
  $$ select 1 from public.declarations where incident_location = 'Reprise' and created_at = '2020-01-01' $$);
rollback;

-- === Remettre une photo à un emplacement déjà lié à une déclaration ===
-- Le citoyen a pu effacer le fichier tant que la déclaration était en attente : le chemin reste en base.
begin;
delete from storage.objects;
set local role authenticated;
select test.connecter('awa');
select test.refuse('le citoyen ne remplace pas le fichier de sa photo : ' || incident_location, format(
  'insert into storage.objects (bucket_id, name) values (''declarations'', %L)', image_url))
from public.declarations where status <> 'EN_ATTENTE';
select test.accepte('le citoyen remet la photo d''une déclaration en attente', format(
  'insert into storage.objects (bucket_id, name) values (''declarations'', %L)', image_url))
from public.declarations where status = 'EN_ATTENTE';
rollback;

-- === Un autre citoyen ===
begin;
set local role authenticated;
select test.connecter('koffi');
select test.lignes('un autre citoyen ne voit aucune déclaration', 0, 'select * from public.declarations');
select test.lignes('un autre citoyen ne marque rien comme retrouvé', 0,
  $$ update public.declarations set status = 'RETROUVE' $$);
select test.lignes('un autre citoyen ne supprime aucune déclaration', 0, 'delete from public.declarations');
select test.lignes('un autre citoyen ne supprime aucune photo', 0, 'delete from storage.objects');
rollback;

-- === Un visiteur non connecté ===
begin;
set local role anon;
select test.refuse('un visiteur ne crée pas de déclaration', $$
  insert into public.declarations (user_id, document_type_id, incident_date, incident_location)
  values ('11111111-1111-4111-8111-111111111111', 1, '2026-01-05', 'Cocody') $$);
select test.lignes('un visiteur ne voit aucune déclaration', 0, 'select * from public.declarations');
select test.lignes('un visiteur ne modifie aucune déclaration', 0,
  $$ update public.declarations set status = 'RETROUVE' $$);
select test.lignes('un visiteur ne supprime aucune déclaration', 0, 'delete from public.declarations');
rollback;
select test.lignes('après ces essais, les cinq déclarations sont intactes', 5,
  'select 1 from public.declarations where incident_location = status::text');

-- === L'admin ===
begin;
set local role authenticated;
select test.connecter('admin');

select test.transitions('admin', array[
  'EN_ATTENTE>EN_TRAITEMENT', 'EN_ATTENTE>RETROUVE',
  'EN_TRAITEMENT>VALIDEE', 'EN_TRAITEMENT>REJETEE', 'EN_TRAITEMENT>RETROUVE',
  'VALIDEE>EN_TRAITEMENT', 'VALIDEE>RETROUVE',
  'REJETEE>EN_TRAITEMENT', 'REJETEE>RETROUVE']);

select test.refuse('un rejet sans motif est refusé (' || cas || ')', format($$
  update public.declarations set status = 'REJETEE', admin_comment = %L where incident_location = 'EN_TRAITEMENT' $$, motif), '23514')
from (values ('absent', null), ('vide', ''), ('espaces', E' \n\t '), ('trop long', repeat('a', 501))) m (cas, motif);
select test.accepte('un motif de 500 caractères est accepté', format($$
  update public.declarations set status = 'REJETEE', admin_comment = %L where incident_location = 'EN_TRAITEMENT' $$, repeat('é', 500)));
select test.accepte('reprendre le traitement efface le motif', $$
  update public.declarations set status = 'EN_TRAITEMENT', admin_comment = null where incident_location = 'REJETEE' $$);
select test.refuse('le motif ne change pas sans changement de statut : ' || s, format($$
  update public.declarations set admin_comment = 'Autre motif' where incident_location = %L $$, s))
from unnest(array['EN_ATTENTE', 'EN_TRAITEMENT', 'VALIDEE', 'REJETEE', 'RETROUVE']) s;

select test.refuse('l''admin ne modifie pas : ' || s, format($$
  update public.declarations set %s where incident_location = 'EN_TRAITEMENT' $$, s))
from unnest(array[
  'document_type_id = 2', 'incident_date = ''2026-01-06''', 'incident_location = ''Ailleurs''',
  'description = ''Autre''', 'image_url = null',
  'image_url = ''11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-000000000006.jpg''',
  'user_id = ''22222222-2222-4222-8222-222222222222'', image_url = null',
  'created_at = ''2020-01-01''']) s;
select test.refuse('l''admin ne modifie pas le contenu en changeant le statut', $$
  update public.declarations set status = 'VALIDEE', description = 'Autre' where incident_location = 'EN_TRAITEMENT' $$);

select test.accepte('l''admin supprime une déclaration : ' || s,
  format('delete from public.declarations where incident_location = %L', s))
from unnest(array['EN_ATTENTE', 'EN_TRAITEMENT', 'VALIDEE', 'REJETEE', 'RETROUVE']) s;
rollback;

-- === Un admin qui est aussi l'auteur : il suit les règles de l'admin ===
begin;
insert into public.declarations (user_id, document_type_id, incident_date, incident_location, status)
values ('99999999-9999-4999-8999-999999999999', 1, '2026-01-05', 'Admin', 'EN_ATTENTE');
set local role authenticated;
select test.connecter('admin');
select test.refuse('un admin ne modifie pas le contenu de sa propre déclaration',
  $$ update public.declarations set description = 'Autre' where incident_location = 'Admin' $$);
rollback;

-- === Sans utilisateur connecté (SQL Editor) : la maintenance reste possible, pas un rejet sans motif ===
select test.accepte('le SQL Editor peut corriger une déclaration',
  $$ update public.declarations set status = 'EN_ATTENTE' where incident_location = 'VALIDEE' $$);
select test.refuse('même le SQL Editor ne rejette pas sans motif',
  $$ update public.declarations set status = 'REJETEE' where incident_location = 'VALIDEE' $$, '23514');
select test.refuse('une déclaration a toujours un statut',
  $$ update public.declarations set status = null where incident_location = 'VALIDEE' $$, '23502');

\echo 'Statuts : tous les tests sont passés.'
