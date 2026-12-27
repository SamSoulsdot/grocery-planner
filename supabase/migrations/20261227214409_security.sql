-- Row Level Security: dati pubblici in sola lettura, documenti visibili solo al proprietario.

do $$
declare
  t text;
begin
  foreach t in array array['chains', 'stores', 'catalog_versions', 'ingredients', 'recipes',
                           'products', 'product_chains', 'prices', 'sync_runs', 'user_documents'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon, authenticated', t);
    execute format('grant select, insert, update, delete on public.%I to service_role', t);
  end loop;
  foreach t in array array['chains', 'stores', 'catalog_versions', 'ingredients', 'recipes',
                           'products', 'product_chains', 'prices', 'sync_runs'] loop
    execute format('grant select on public.%I to anon, authenticated', t);
  end loop;
end
$$;
grant usage on all sequences in schema public to service_role;

create policy "lettura pubblica" on public.chains for select using (true);
create policy "lettura pubblica" on public.stores for select using (true);
create policy "solo catalogo attivo" on public.catalog_versions for select using (active);
create policy "lettura pubblica" on public.ingredients for select using (true);
create policy "solo ricette verificate" on public.recipes for select using (verified);
create policy "lettura pubblica" on public.products for select using (true);
create policy "lettura pubblica" on public.product_chains for select using (true);
create policy "lettura pubblica" on public.prices for select using (true);
create policy "lettura pubblica" on public.sync_runs for select using (true);

grant select, insert, update, delete on public.user_documents to authenticated;
create policy "solo il proprietario" on public.user_documents for all to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()));

-- Cancellazione dell'account: elimina l'utente e, a cascata, i suoi documenti.
create function public.delete_own_account() returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'accesso richiesto' using errcode = '42501';
  end if;
  delete from auth.users where id = auth.uid();
end
$$;
revoke all on function public.delete_own_account() from public, anon;
grant execute on function public.delete_own_account() to authenticated;
