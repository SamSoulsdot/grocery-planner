-- SOLO TEST: riproduce i ruoli e lo schema auth che Supabase fornisce già pronti.
do $$ begin
  if not exists (select from pg_roles where rolname = 'anon') then
    create role anon nologin noinherit;
    create role authenticated nologin noinherit;
    create role service_role nologin noinherit bypassrls;
  end if;
end $$;
create schema auth;
create table auth.users (id uuid primary key, email text);
create function auth.uid() returns uuid language sql stable as $$
  select nullif(nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'sub', '')::uuid
$$;
grant usage on schema auth, public to anon, authenticated, service_role;
-- Estensione http simulata: risponde con le righe di fake_answers, nell'ordine, per gli indirizzi che corrispondono.
create schema extensions;
create table extensions.fake_answers (id serial, pattern text, status integer, content text, remaining integer default 1);
create table extensions.fake_requests (id serial, url text);
create function extensions.http_set_curlopt(text, text) returns boolean language sql as 'select true';
create function extensions.http_get(url text) returns table (status integer, content text) language plpgsql as $$
declare
  answer extensions.fake_answers;
begin
  insert into extensions.fake_requests (url) values (http_get.url);
  select * into answer from extensions.fake_answers a where http_get.url like a.pattern and a.remaining > 0 order by a.id limit 1;
  if not found then
    raise exception 'Could not resolve host';
  end if;
  update extensions.fake_answers a set remaining = a.remaining - 1 where a.id = answer.id;
  return query select answer.status, answer.content;
end
$$;
grant execute on function auth.uid() to anon, authenticated, service_role;
