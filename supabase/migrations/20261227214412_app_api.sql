-- Interfaccia usata direttamente dall'app attraverso le API di Supabase.

-- Ultima osservazione verificata per catena, prodotto e tipo di prezzo, senza offerte scadute.
create view public.current_prices with (security_invoker = true) as
select distinct on (chain_id, ingredient_id, ean, is_promo)
  id, chain_id as "chainId", store_ref as "storeRef", ean, ingredient_id as "ingredientId", price, amount,
  observed_on as "observedOn", is_promo as "isPromo", regular_price as "regularPrice",
  valid_from as "validFrom", valid_to as "validTo", status, source
from public.prices
where status = 'verified' and ingredient_id is not null
  and (not is_promo or valid_to is null or valid_to >= current_date)
order by chain_id, ingredient_id, ean, is_promo, observed_on desc, id desc;
revoke all on public.current_prices from anon, authenticated;
grant select on public.current_prices to anon, authenticated, service_role;

-- Scrive un documento solo se nessun altro dispositivo lo ha modificato dopo p_base_revision (0: mai salvato).
-- Risponde con il documento salvato oppure, se saved è falso, con quello presente.
create function public.save_document(p_kind text, p_base_revision integer, p_payload jsonb) returns jsonb
language plpgsql security invoker set search_path = ''
as $$
declare
  owner uuid := auth.uid();
  document public.user_documents;
  saved boolean;
begin
  if owner is null then
    raise exception 'accesso richiesto' using errcode = '42501';
  end if;
  if p_base_revision = 0 then
    insert into public.user_documents (user_id, kind, payload) values (owner, p_kind, p_payload)
      on conflict (user_id, kind) do nothing returning * into document;
  else
    update public.user_documents set payload = p_payload, revision = revision + 1, updated_at = now()
      where user_id = owner and kind = p_kind and revision = p_base_revision returning * into document;
  end if;
  saved := found;
  if not saved then
    select * into document from public.user_documents where user_id = owner and kind = p_kind;
  end if;
  return jsonb_build_object('saved', saved, 'document', case when document.kind is not null then jsonb_build_object(
    'kind', document.kind, 'revision', document.revision, 'updatedAt', document.updated_at, 'payload', document.payload) end);
end
$$;
revoke all on function public.save_document(text, integer, jsonb) from public, anon;
grant execute on function public.save_document(text, integer, jsonb) to authenticated;
