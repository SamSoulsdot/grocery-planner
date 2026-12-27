-- Caricamento dei dati aperti e aggiornamento notturno dei prezzi, eseguiti dal database stesso.
-- Lo schema private non è esposto dalle API.

create schema private;
revoke all on schema private from public;
grant usage on schema private to service_role;

-- Regole generate da backend/app/connectors/build_rules.py (data/build/rules.json).
create table private.chain_rules (
  chain_id text primary key references public.chains (id) on delete cascade,
  store_pattern text not null,
  exclude_pattern text
);
create table private.ingredient_rules (
  position integer primary key,
  ingredient_id text not null unique,
  categories text[] not null,
  include text not null,
  exclude text not null
);
create table private.loose_categories (tag text primary key, ingredient_id text not null);
alter table private.chain_rules enable row level security;
alter table private.ingredient_rules enable row level security;
alter table private.loose_categories enable row level security;
grant select, insert, update, delete on all tables in schema private to service_role;

-- Sostituisce catalogo, negozi, prodotti e regole in un'unica transazione. I prezzi e i documenti non cambiano.
create function private.load_data(p_catalog jsonb, p_stores jsonb, p_products jsonb, p_rules jsonb) returns void
language plpgsql set search_path = ''
as $$
begin
  update public.catalog_versions set active = false where active;
  insert into public.catalog_versions (version, schema_version, payload, active)
    values (p_catalog ->> 'version', (p_catalog ->> 'schemaVersion')::integer, p_catalog, true)
    on conflict (version) do update set payload = excluded.payload, active = true, loaded_at = now();

  insert into public.ingredients (id, name, department, unit, diet, allergens, possible_allergens)
    select id, name, department, unit, diet, allergens, "possibleAllergens"
    from jsonb_to_recordset(p_catalog -> 'ingredients')
      as i (id text, name text, department text, unit text, diet text, allergens text[], "possibleAllergens" text[])
    on conflict (id) do update set name = excluded.name, department = excluded.department, unit = excluded.unit,
      diet = excluded.diet, allergens = excluded.allergens, possible_allergens = excluded.possible_allergens;

  delete from public.recipes where true;
  insert into public.recipes (id, title, cuisine, kind, servings, total_minutes, difficulty, diet, allergens,
      possible_allergens, source_url, source_license, verified, payload)
    select r.id, r.title, r.cuisine, r.kind, r.servings, r."totalMinutes", r.difficulty, r.diet, r.allergens,
      r."possibleAllergens", r.source ->> 'url', r.source ->> 'license', r.verified, item
    from jsonb_array_elements(p_catalog -> 'recipes') item, jsonb_to_record(item) as r (
      id text, title text, cuisine text, kind text, servings integer, "totalMinutes" integer, difficulty text,
      diet text, allergens text[], "possibleAllergens" text[], source jsonb, verified boolean);

  insert into public.chains (id, name, website)
    select id, name, website from jsonb_to_recordset(p_rules -> 'chains') as c (id text, name text, website text)
    on conflict (id) do update set name = excluded.name, website = excluded.website;
  delete from private.chain_rules where true;
  insert into private.chain_rules (chain_id, store_pattern, exclude_pattern)
    select id, "storePattern", "excludePattern"
    from jsonb_to_recordset(p_rules -> 'chains') as c (id text, "storePattern" text, "excludePattern" text);
  delete from private.ingredient_rules where true;
  insert into private.ingredient_rules (position, ingredient_id, categories, include, exclude)
    select position, rule ->> 'id', array(select jsonb_array_elements_text(rule -> 'categories')),
      rule ->> 'include', rule ->> 'exclude'
    from jsonb_array_elements(p_rules -> 'ingredients') with ordinality as r (rule, position);
  delete from private.loose_categories where true;
  insert into private.loose_categories select key, value from jsonb_each_text(p_rules -> 'loose');

  -- Righe compatte: id, catena, nome, indirizzo, città, CAP, latitudine, longitudine.
  delete from public.stores where true;
  insert into public.stores (id, chain_id, name, address, city, postcode, lat, lon, source, source_release)
    select s ->> 0, s ->> 1, s ->> 2, s ->> 3, s ->> 4, s ->> 5, (s ->> 6)::double precision,
      (s ->> 7)::double precision, p_stores ->> 'source', p_stores ->> 'release'
    from jsonb_array_elements(p_stores -> 'rows') s;

  insert into public.products (ean, name, brand, amount, unit, ingredient_id, source, source_url, source_updated_on)
    select p.ean, p.name, p.brand, p.amount, p.unit, i.id, p_products ->> 'source',
      'https://world.openfoodfacts.org/product/' || p.ean, p.updated_at
    from jsonb_to_recordset(p_products -> 'products') as p (ean text, name text, brand text, amount numeric,
      unit text, ingredient_id text, updated_at date) left join public.ingredients i on i.id = p.ingredient_id
    on conflict (ean) do update set name = excluded.name, brand = excluded.brand, amount = excluded.amount,
      unit = excluded.unit, ingredient_id = excluded.ingredient_id, source_updated_on = excluded.source_updated_on;
  insert into public.product_chains (ean, chain_id, availability)
    select p ->> 'ean', jsonb_array_elements_text(p -> 'chains'), 'declared'
    from jsonb_array_elements(p_products -> 'products') p
    on conflict (ean, chain_id) do nothing;
end
$$;

create function private.positive(p_value text) returns numeric
language sql immutable set search_path = ''
as $$
  select case when p_value ~ '^\s*\+?(\d+\.?\d*|\.\d+)([eE][+-]?\d{1,2})?\s*$' then nullif(trim(p_value)::numeric, 0) end
$$;

-- Contenuto della confezione in g, ml o pezzi: prima i campi strutturati, poi il testo ("6 x 1,5 l", "10 uova").
create function private.package(p_product jsonb) returns table (amount numeric, unit text)
language plpgsql immutable set search_path = ''
as $$
declare
  declared numeric := private.positive(p_product ->> 'product_quantity');
  label text := coalesce(p_product ->> 'quantity', '');
  measure text := lower(coalesce(p_product ->> 'product_quantity_unit', ''));
  part text[];
begin
  if declared is null or measure not in ('g', 'kg', 'ml', 'l', 'cl') then
    part := regexp_match(label, '(?:(\d+)\s*x\s*)?(\d+(?:[.,]\d+)?)\s*(kg|g|gr|l|lt|cl|ml)\y', 'i');
    if part is null then
      part := regexp_match(label, '\y(\d{1,2})\s*(?:uova|pz|pezzi|eggs)\y', 'i');
      if part is not null then
        return query select part[1]::numeric, 'pz';
      end if;
      return;
    end if;
    declared := coalesce(part[1], '1')::numeric * replace(part[2], ',', '.')::numeric;
    measure := lower(part[3]);
  end if;
  return query select
    declared * case when measure in ('kg', 'l', 'lt') then 1000 when measure = 'cl' then 10 else 1 end,
    case when measure in ('g', 'gr', 'kg') then 'g' else 'ml' end;
end
$$;

-- Salva una pagina di Open Prices. Ogni riga è un prezzo visto in un negozio e in una data; la fonte non dichiara
-- la scadenza degli sconti, quindi valid_to resta vuoto. Le righe incomplete o di altri negozi sono ignorate.
create function private.import_open_prices(p_chain text, p_items jsonb, p_today date) returns integer
language sql set search_path = ''
as $$
  with item as (
    select distinct on (i ->> 'id')
      i ->> 'id' as id, private.positive(i ->> 'price') as price,
      case when i ->> 'date' ~ '^\d{4}-\d{2}-\d{2}$' and pg_input_is_valid(i ->> 'date', 'date')
        then (i ->> 'date')::date end as observed,
      coalesce(i #>> '{location,osm_name}', '') as store, coalesce(i #>> '{location,osm_brand}', '') as brand,
      coalesce(i #>> '{location,osm_address_city}', '') as city, nullif(i ->> 'product_code', '') as ean,
      coalesce(i ->> 'type', '') = 'CATEGORY' as loose, coalesce(i ->> 'category_tag', '') as tag,
      i ->> 'price_per' as per, i -> 'product' as product,
      lower(coalesce(nullif(i #>> '{product,product_name}', ''), i ->> 'product_name', '')) as name,
      coalesce((i ->> 'price_is_discounted')::boolean, false) as promo,
      private.positive(i ->> 'price_without_discount') as regular
    from jsonb_array_elements(p_items) with ordinality as x (i, n)
    -- Le svendite di singoli pezzi vicini alla scadenza non sono prezzi ripetibili.
    where i ->> 'currency' = 'EUR' and coalesce(i ->> 'id', '') not in ('', '0')
      and i ->> 'discount_type' is distinct from 'EXPIRES_SOON'
    order by i ->> 'id', n desc
  ), usable as (
    select item.*, package.amount, package.unit, ingredient.id as ingredient_id
    from item
    join private.chain_rules c on c.chain_id = p_chain and item.store ~* c.store_pattern
      -- Il solo marchio non basta: la fonte lo assegna anche a negozi indipendenti.
      and not (c.exclude_pattern is not null and item.store || ' ' || item.brand ~* c.exclude_pattern)
    cross join lateral (
      select * from private.package(item.product) where not item.loose
      union all
      select amount, unit from (values ('KILOGRAM', 1000::numeric, 'g'), ('LITER', 1000, 'ml'), ('UNIT', 1, 'pz'))
        as v (per, amount, unit) where item.loose and v.per = item.per
    ) package
    left join lateral (
      select coalesce(
        case when item.loose then (select l.ingredient_id from private.loose_categories l where l.tag = item.tag) end,
        case when item.loose then (
          select r.ingredient_id from private.ingredient_rules r join public.ingredients known on known.id = r.ingredient_id
          where item.tag = any (r.categories) order by r.position limit 1)
        else (
          -- Servono categoria e nome insieme; fra più candidati vince la categoria elencata per prima.
          select r.ingredient_id
          from private.ingredient_rules r
          join public.ingredients known on known.id = r.ingredient_id
          cross join lateral (
            select min(rank) as rank from unnest(r.categories) with ordinality as t (tag, rank)
            where jsonb_typeof(item.product -> 'categories_tags') = 'array' and item.product -> 'categories_tags' ? t.tag
          ) best
          where best.rank is not null and item.name ~ r.include and not (r.exclude <> '' and item.name ~ r.exclude)
          order by best.rank, r.position limit 1)
        end) as id
    ) found on true
    left join public.ingredients ingredient on ingredient.id = found.id
    where item.price is not null and item.observed <= p_today
      and (ingredient.id is null or ingredient.unit = package.unit)
      and (ingredient.id is not null or item.ean is not null)
  ), saved as (
    insert into public.prices (chain_id, store_ref, ean, ingredient_id, price, amount, unit, observed_on, is_promo,
        regular_price, status, source, source_ref)
      select p_chain, nullif(concat_ws(', ', nullif(store, ''), nullif(city, '')), ''), ean, ingredient_id, price,
        amount, unit, observed, promo, case when promo then regular end, 'verified', 'Open Prices', id
      from usable
      on conflict (source, source_ref) do update set price = excluded.price, amount = excluded.amount,
        unit = excluded.unit, ingredient_id = excluded.ingredient_id, observed_on = excluded.observed_on,
        is_promo = excluded.is_promo, regular_price = excluded.regular_price, updated_at = now()
      returning ean, observed_on
  ), seen as (
    -- Un prezzo letto in negozio prova che il prodotto c'era in quella data.
    update public.product_chains c set availability = 'verified', verified_on = greatest(c.verified_on, s.observed_on)
      from (select ean, max(observed_on) as observed_on from saved where ean is not null group by ean) s
      where c.ean = s.ean and c.chain_id = p_chain
  )
  select count(*)::integer from saved
$$;

-- Legge un indirizzo, riprovando se il servizio è occupato. p_pause accorcia le attese nei test.
create function private.fetch(p_url text, p_pause double precision) returns text
language plpgsql set search_path = ''
as $$
declare
  answer record;
  problem text;
begin
  for attempt in 0..3 loop
    if attempt > 0 then
      perform pg_sleep(2 ^ attempt * p_pause);
    end if;
    begin
      perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '30000');
      perform extensions.http_set_curlopt('CURLOPT_USERAGENT', 'GroceryPlanner/0.2 (sincronizzazione prezzi)');
      select status, content into answer from extensions.http_get(p_url);
    exception when others then
      problem := sqlerrm;
      continue;
    end;
    if answer.status = 200 then
      return answer.content;
    end if;
    problem := 'HTTP ' || answer.status;
    exit when answer.status <> 429 and answer.status < 500;
  end loop;
  raise exception 'Fonte non raggiungibile: %', problem;
end
$$;

-- Aggiorna i prezzi di tutte le catene. Una catena che fallisce viene annullata, registrata e non ferma le altre.
create function private.refresh_open_prices(p_today date default current_date, p_pause double precision default 1) returns jsonb
language plpgsql set search_path = ''
as $$
declare
  chain record;
  run bigint;
  total integer;
  page integer;
  pages integer;
  answer jsonb;
  result jsonb := '{}';
begin
  for chain in select c.id, c.name from public.chains c join private.chain_rules r on r.chain_id = c.id order by c.id loop
    insert into public.sync_runs (chain_id, source, status, started_at)
      values (chain.id, 'Open Prices', 'running', clock_timestamp()) returning id into run;
    begin
      total := 0;
      page := 1;
      pages := 1;
      while page <= least(pages, 20) loop
        answer := private.fetch(format(
          'https://prices.openfoodfacts.org/api/v1/prices?location__osm_address_country_code=IT&location__osm_name__like=%s'
          '&date__gte=%s&currency=EUR&duplicate_of__isnull=true&order_by=-date&size=100&page=%s',
          replace(chain.name, ' ', '%20'), p_today - 180, page), p_pause)::jsonb;
        if jsonb_typeof(answer -> 'items') is distinct from 'array' then
          raise exception 'Open Prices ha cambiato formato di risposta';
        end if;
        total := total + private.import_open_prices(chain.id, answer -> 'items', p_today);
        pages := coalesce((answer ->> 'pages')::integer, 1);
        page := page + 1;
        perform pg_sleep(0.5 * p_pause);
      end loop;
      update public.sync_runs set status = 'ok', items = total, finished_at = clock_timestamp() where id = run;
      result := result || jsonb_build_object(chain.id, total);
    exception when others then
      update public.sync_runs set status = 'error', error = left(sqlerrm, 200), finished_at = clock_timestamp() where id = run;
      result := result || jsonb_build_object(chain.id, null);
    end;
  end loop;
  delete from public.prices where observed_on < p_today - 365;
  delete from public.sync_runs where started_at < now() - interval '90 days';
  return result;
end
$$;

-- Carica i dati pubblicati nel repository a un commit preciso, così il contenuto è sempre quello controllato.
create function private.load_from_repository(p_commit text) returns void
language plpgsql set search_path = ''
as $$
declare
  base text := 'https://raw.githubusercontent.com/SamSoulsdot/grocery-planner/' || p_commit || '/data/build/';
begin
  if p_commit !~ '^[0-9a-f]{40}$' then
    raise exception 'Serve l''identificativo completo di un commit';
  end if;
  perform private.load_data(private.fetch(base || 'catalog.json', 1)::jsonb, private.fetch(base || 'stores.json', 1)::jsonb,
    private.fetch(base || 'products.json', 1)::jsonb, private.fetch(base || 'rules.json', 1)::jsonb);
end
$$;

revoke all on all functions in schema private from public;
grant execute on function private.load_data(jsonb, jsonb, jsonb, jsonb) to service_role;

-- Le estensioni e la programmazione esistono solo su Supabase, non nel PostgreSQL dei test.
do $$
begin
  if exists (select from pg_available_extensions where name = 'http') then
    create extension if not exists http with schema extensions;
  end if;
  if exists (select from pg_available_extensions where name = 'pg_cron') then
    create extension if not exists pg_cron with schema pg_catalog;
    perform cron.schedule('prezzi-open-prices', '23 4 * * *', 'select private.refresh_open_prices()');
  end if;
end
$$;
