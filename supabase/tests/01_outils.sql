-- Outils et comptes fictifs partagés par les tests de la base.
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

-- Réussit seulement si la requête est refusée avec le code attendu :
-- 42501 (manque de droits) par défaut, 23514 pour une contrainte CHECK
create function test.refuse(cas text, requete text, code text default '42501')
returns void language plpgsql as $$
begin
  begin
    execute requete;
  exception when others then
    if sqlstate <> code then
      raise exception 'ECHEC - % : refus % au lieu de % (%)', cas, sqlstate, code, sqlerrm;
    end if;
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
