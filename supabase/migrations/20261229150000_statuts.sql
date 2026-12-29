-- PertePiece : statuts d'une déclaration
-- À LANCER dans Supabase > SQL Editor, après 20261228140000_photos_privees.sql
-- et juste avant de fusionner la PR des statuts.
-- Tout passe ou rien ne passe : en cas d'erreur, aucune modification n'est gardée.
begin;

-- 1. Une déclaration a toujours un statut
update public.declarations set status = 'EN_ATTENTE' where status is null;
alter table public.declarations alter column status set not null;

-- 2. Un rejet a toujours un motif, que le citoyen peut lire.
--    coalesce : sans lui, un motif NULL donnerait un résultat NULL, qu'une contrainte accepte.
--    not valid : s'applique à toute nouvelle écriture, sans échouer sur d'anciennes lignes.
alter table public.declarations
  add constraint motif_de_rejet check (
    status <> 'REJETEE'
    or (coalesce(admin_comment, '') ~ '\S' and char_length(admin_comment) <= 500)
  ) not valid;

-- 3. Qui peut changer quoi, selon le statut.
--    Un trigger, car les règles RLS ne comparent pas l'ancienne ligne à la nouvelle.
create function public.controler_declaration()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  admin boolean;
  modifiables text[];
begin
  -- Pas d'utilisateur connecté : maintenance depuis le SQL Editor.
  -- Un visiteur de l'API n'arrive pas ici : les règles RLS l'arrêtent.
  if auth.uid() is null then
    return new;
  end if;

  if tg_op = 'INSERT' then
    if new.admin_comment is not null then
      raise exception 'Le motif est réservé à l''administrateur' using errcode = '42501';
    end if;
    -- L'heure du serveur, quoi qu'envoie l'app : une déclaration ne peut pas être antidatée
    new.created_at := now();
    new.updated_at := now();
    return new;
  end if;

  admin := public.is_admin();

  if new.status <> old.status and not (
    case
      when old.status = 'RETROUVE' then false
      when new.status = 'RETROUVE' then true
      when not admin then false
      when old.status = 'EN_TRAITEMENT' then new.status in ('VALIDEE', 'REJETEE')
      else new.status = 'EN_TRAITEMENT'
    end
  ) then
    raise exception 'Une déclaration % ne peut pas passer à %', old.status, new.status
      using errcode = '42501';
  end if;

  -- Toute colonne absente de la liste est protégée, même une colonne ajoutée plus tard.
  -- updated_at ne porte aucune décision et peut être tenu à jour par la base.
  modifiables := case
    when admin and new.status <> old.status then array['status', 'admin_comment', 'updated_at']
    when not admin and old.status = 'EN_ATTENTE' then array['status', 'updated_at',
      'document_type_id', 'incident_date', 'incident_location', 'description', 'image_url']
    else array['status', 'updated_at']
  end;
  if to_jsonb(new) - modifiables is distinct from to_jsonb(old) - modifiables then
    raise exception 'Cette modification n''est pas autorisée sur une déclaration %', old.status
      using errcode = '42501';
  end if;
  return new;
end;
$$;
create trigger controler_declaration
  before insert or update on public.declarations
  for each row execute function public.controler_declaration();

-- 4. Le citoyen ne supprime plus une déclaration en cours d'examen ou jugée
drop policy "Suppression Declarations" on public.declarations;
create policy "Suppression Declarations"
  on public.declarations for delete to authenticated
  using (
    (select public.is_admin())
    or ((select auth.uid()) = user_id and status in ('EN_ATTENTE', 'RETROUVE'))
  );

-- 5. Sa photo suit la même règle. Une photo liée à aucune déclaration reste effaçable :
--    c'est le cas de l'ancienne photo après un remplacement.
drop policy "Suppression de ses photos ou admin" on storage.objects;
create policy "Suppression de ses photos ou admin"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'declarations'
    and (
      (select public.is_admin())
      or (
        (storage.foldername(name))[1] = (select auth.uid())::text
        and not exists (
          select 1 from public.declarations d
          where d.image_url = objects.name and d.status not in ('EN_ATTENTE', 'RETROUVE')
        )
      )
    )
  );

-- 6. Le fichier d'une photo ne se remplace plus une fois la déclaration traitée.
--    Sinon, le citoyen pourrait l'effacer en attente, puis en envoyer un autre au même chemin
--    après la décision : image_url ne changerait pas, et le trigger ne verrait rien.
drop policy "Envoi de photos dans son dossier" on storage.objects;
create policy "Envoi de photos dans son dossier"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'declarations'
    and public.chemin_photo_valide(name, (select auth.uid()))
    and not exists (
      select 1 from public.declarations d
      where d.image_url = objects.name and d.status <> 'EN_ATTENTE'
    )
  );

commit;
