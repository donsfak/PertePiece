-- PertePiece : correctif de sécurité
-- DÉJÀ LANCÉ dans Supabase (confirmé le 2026-12-28). Ne pas relancer ni modifier :
-- tout nouveau changement va dans une nouvelle migration.
-- Tout passe ou rien ne passe : en cas d'erreur, aucune modification n'est gardée.
begin;

-- 1. « L'utilisateur connecté est-il admin ? »
create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.profiles
    where id = (select auth.uid()) and role = 'ADMIN'
  );
$$;
revoke execute on function public.is_admin() from public, anon;
grant execute on function public.is_admin() to authenticated;

-- 2. Inscription : toujours CITOYEN.
--    Avant, toute adresse contenant « admin » donnait le rôle ADMIN.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.profiles (id, full_name, role)
  values (
    new.id,
    coalesce(nullif(trim(new.raw_user_meta_data ->> 'full_name'), ''), 'Utilisateur sans nom'),
    'CITOYEN'
  )
  on conflict (id) do nothing;
  return new;
end;
$$;

-- 3. Suppression de compte : réservée aux admins.
--    Avant, aucun contrôle : n'importe qui pouvait supprimer n'importe quel compte.
create or replace function public.delete_user_account(target_user_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not public.is_admin() then
    raise exception 'Action réservée aux administrateurs' using errcode = '42501';
  end if;
  if target_user_id = auth.uid() then
    raise exception 'Un administrateur ne peut pas supprimer son propre compte ici'
      using errcode = '42501';
  end if;

  delete from public.declarations where user_id = target_user_id;
  -- Le trigger vient d'archiver ces lignes : on efface aussi ces copies
  delete from public.archives_declarations where original_user_id = target_user_id;
  delete from public.profiles where id = target_user_id;
  delete from auth.users where id = target_user_id;
end;
$$;
revoke execute on function public.delete_user_account(uuid) from public, anon;
grant execute on function public.delete_user_account(uuid) to authenticated;

-- 4. Profils : chacun voit le sien, l'admin les voit tous
drop policy "Lecture Profils Public" on public.profiles;
create policy "Lecture de son profil ou admin"
  on public.profiles for select to authenticated
  using ((select auth.uid()) = id or (select public.is_admin()));

-- 5. Une nouvelle déclaration est toujours en attente
drop policy "Creation Declarations" on public.declarations;
create policy "Creation Declarations"
  on public.declarations for insert to authenticated
  with check (
    (select auth.uid()) = user_id
    and (status is null or status = 'EN_ATTENTE')
  );

-- 6. Envoi de photos : il faut être connecté
drop policy "Upload General phddfd_1" on storage.objects;
create policy "Envoi de photos par un utilisateur connecte"
  on storage.objects for insert to authenticated
  with check (bucket_id = 'declarations');

commit;
