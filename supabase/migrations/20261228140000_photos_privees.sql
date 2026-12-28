-- PertePiece : photos privées
-- À LANCER dans Supabase > SQL Editor, juste avant de fusionner la PR des photos :
-- l'ancienne version de l'app ne pourra plus envoyer de photo ensuite.
-- Tout passe ou rien ne passe : en cas d'erreur, aucune modification n'est gardée.
begin;

-- 1. Une photo est rangée dans le dossier de son propriétaire, sous un nom aléatoire :
--    <id du citoyen>/<uuid>.jpg
create function public.chemin_photo_valide(chemin text, proprietaire uuid)
returns boolean
language sql
immutable
set search_path = ''
as $$
  select chemin ~ (
    '^' || proprietaire::text
    || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
  );
$$;

-- 2. Le stockage n'accepte que des images JPEG, PNG ou WebP de 5 Mo au maximum
do $$
begin
  update storage.buckets
  set public = false,
      file_size_limit = 5 * 1024 * 1024,
      allowed_mime_types = array['image/jpeg', 'image/png', 'image/webp']
  where id = 'declarations';
  if not found then
    raise exception 'Le bucket « declarations » est introuvable';
  end if;
end;
$$;

-- 3. Envoi : seulement dans son propre dossier.
--    Sans règle UPDATE, personne ne peut remplacer ni déplacer une photo existante.
drop policy "Envoi de photos par un utilisateur connecte" on storage.objects;
create policy "Envoi de photos dans son dossier"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'declarations'
    and public.chemin_photo_valide(name, (select auth.uid()))
  );

-- 4. Lecture et suppression : le propriétaire ou l'admin
create policy "Lecture de ses photos ou admin"
  on storage.objects for select to authenticated
  using (
    bucket_id = 'declarations'
    and (
      (storage.foldername(name))[1] = (select auth.uid())::text
      or (select public.is_admin())
    )
  );
create policy "Suppression de ses photos ou admin"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'declarations'
    and (
      (storage.foldername(name))[1] = (select auth.uid())::text
      or (select public.is_admin())
    )
  );

-- 5. Une déclaration ne peut désigner qu'une photo de son propre auteur.
--    Sinon, un citoyen pourrait faire effacer la photo d'un autre par l'admin.
--    Un trigger plutôt qu'une contrainte : les anciennes adresses web déjà enregistrées
--    restent en place et n'empêchent pas de changer le statut de ces déclarations.
create function public.verifier_photo_declaration()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.image_url is null then
    return new;
  end if;
  if tg_op = 'UPDATE'
     and new.image_url is not distinct from old.image_url
     and new.user_id = old.user_id then
    return new;
  end if;
  if public.chemin_photo_valide(new.image_url, new.user_id) is not true then
    raise exception 'Cette photo n''appartient pas à l''auteur de la déclaration'
      using errcode = '42501';
  end if;
  return new;
end;
$$;
create trigger verifier_photo_declaration
  before insert or update on public.declarations
  for each row execute function public.verifier_photo_declaration();

-- 6. La photo est effacée avec la déclaration : l'archive n'en garde pas le chemin
create function public.archiver_sans_photo()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.image_url := null;
  return new;
end;
$$;
create trigger archiver_sans_photo
  before insert or update on public.archives_declarations
  for each row execute function public.archiver_sans_photo();

commit;
