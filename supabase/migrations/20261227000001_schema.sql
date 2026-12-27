-- Grocery Planner: schema iniziale.
-- Dati pubblici (catene, negozi, prodotti, prezzi, ricette) e documenti privati degli utenti.

create table public.chains (
  id text primary key check (id ~ '^[a-z]+$'),
  name text not null,
  website text not null
);

create table public.stores (
  id text primary key,
  chain_id text not null references public.chains (id) on delete cascade,
  name text not null,
  address text not null default '',
  city text not null default '',
  postcode text not null check (postcode ~ '^[0-9]{5}$'),
  lat double precision not null check (lat between 35 and 48),
  lon double precision not null check (lon between 6 and 19),
  source text not null,
  source_release text not null
);
create index stores_chain_position_idx on public.stores (chain_id, lat, lon);
create index stores_postcode_idx on public.stores (postcode);

create table public.catalog_versions (
  version text primary key,
  schema_version integer not null,
  payload jsonb not null,
  loaded_at timestamptz not null default now(),
  active boolean not null default false
);
create unique index catalog_versions_one_active_idx on public.catalog_versions (active) where active;

create table public.ingredients (
  id text primary key,
  name text not null,
  department text not null,
  unit text not null check (unit in ('g', 'ml', 'pz')),
  diet text not null check (diet in ('vegan', 'vegetarian', 'fish', 'meat')),
  allergens text[] not null,
  possible_allergens text[] not null
);

create table public.recipes (
  id text primary key,
  title text not null,
  cuisine text not null,
  kind text not null check (kind in ('primo', 'secondo', 'piatto_unico', 'zuppa', 'contorno', 'colazione')),
  servings integer not null check (servings > 0),
  total_minutes integer not null check (total_minutes > 0),
  difficulty text not null check (difficulty in ('facile', 'media', 'impegnativa')),
  diet text not null check (diet in ('vegan', 'vegetarian', 'fish', 'meat')),
  allergens text[] not null,
  possible_allergens text[] not null,
  source_url text not null,
  source_license text not null,
  verified boolean not null,
  payload jsonb not null
);
create index recipes_filters_idx on public.recipes (kind, diet, total_minutes) where verified;
create index recipes_allergens_idx on public.recipes using gin (allergens, possible_allergens);

create table public.products (
  ean text primary key check (ean ~ '^[0-9]{8,14}$'),
  name text not null,
  brand text not null default '',
  amount numeric check (amount > 0),
  unit text check (unit in ('g', 'ml', 'pz')),
  ingredient_id text references public.ingredients (id) on delete set null,
  source text not null,
  source_url text not null,
  source_updated_on date not null
);
create index products_ingredient_idx on public.products (ingredient_id);

create table public.product_chains (
  ean text not null references public.products (ean) on delete cascade,
  chain_id text not null references public.chains (id) on delete cascade,
  availability text not null check (availability in ('declared', 'verified')),
  verified_on date,
  primary key (ean, chain_id),
  -- La disponibilità è "verificata" solo se qualcuno l'ha osservata in una data precisa.
  check ((availability = 'verified') = (verified_on is not null))
);

create table public.prices (
  id bigint generated always as identity primary key,
  chain_id text not null references public.chains (id) on delete cascade,
  store_ref text,
  ean text,
  ingredient_id text references public.ingredients (id) on delete cascade,
  price numeric(10, 3) not null check (price > 0),
  amount numeric not null check (amount > 0),
  unit text not null check (unit in ('g', 'ml', 'pz')),
  currency text not null default 'EUR' check (currency = 'EUR'),
  observed_on date not null,
  is_promo boolean not null default false,
  regular_price numeric(10, 3) check (regular_price > 0),
  valid_from date,
  valid_to date,
  status text not null check (status in ('verified', 'estimated')),
  source text not null,
  source_ref text not null,
  updated_at timestamptz not null default now(),
  unique (source, source_ref),
  check (ean is not null or ingredient_id is not null),
  check (valid_to is null or valid_from is null or valid_to >= valid_from)
);
create index prices_lookup_idx on public.prices (chain_id, ingredient_id, observed_on desc);
create index prices_ean_idx on public.prices (ean) where ean is not null;

create table public.sync_runs (
  id bigint generated always as identity primary key,
  chain_id text references public.chains (id) on delete cascade,
  source text not null,
  started_at timestamptz not null default now(),
  finished_at timestamptz,
  status text not null check (status in ('running', 'ok', 'error')),
  items integer not null default 0,
  error text
);
create index sync_runs_latest_idx on public.sync_runs (chain_id, source, started_at desc);

create table public.user_documents (
  user_id uuid not null references auth.users (id) on delete cascade,
  kind text not null check (kind in ('profile', 'pantry', 'plan', 'shopping_list', 'prices')),
  payload jsonb not null check (jsonb_typeof(payload) = 'object' and pg_column_size(payload) < 1048576),
  revision integer not null default 1 check (revision > 0),
  updated_at timestamptz not null default now(),
  primary key (user_id, kind)
);
