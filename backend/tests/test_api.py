import time
import uuid

import jwt
import psycopg
import pytest
from cryptography.hazmat.primitives.asymmetric import ec
from fastapi.testclient import TestClient

from app.auth import TokenVerifier
from app.config import Settings
from app.main import create_app
from tests.conftest import ISSUER, bearer


def test_health(client):
    body = client.get("/health").json()
    assert body["status"] == "ok" and body["database"] and body["catalogVersion"]


def test_catalog_uses_etag(client):
    first = client.get("/v1/catalog")
    assert first.status_code == 200 and len(first.json()["recipes"]) >= 90
    again = client.get("/v1/catalog", headers={"If-None-Match": first.headers["etag"]})
    assert again.status_code == 304 and not again.content


def test_recipe_filters_exclude_possible_allergens(client):
    everything = client.get("/v1/recipes", params={"limit": 100}).json()
    safe = client.get("/v1/recipes", params={"limit": 100, "excludeAllergens": ["latte", "glutine"]}).json()
    assert 0 < len(safe) < len(everything)
    for recipe in safe:
        assert not {"latte", "glutine"} & {*recipe["allergens"], *recipe["possibleAllergens"]}


def test_unknown_allergen_is_an_error_not_ignored(client):
    assert client.get("/v1/recipes", params={"excludeAllergens": "lattte"}).status_code == 422


def test_diet_and_time_filters(client):
    vegan = client.get("/v1/recipes", params={"diet": "vegan", "maxMinutes": 30, "limit": 100}).json()
    assert vegan and all(r["diet"] == "vegan" and r["totalMinutes"] <= 30 for r in vegan)
    assert client.get("/v1/recipes", params={"diet": "carnivoro"}).status_code == 422


def test_recipe_detail(client):
    listed = client.get("/v1/recipes", params={"limit": 1}).json()[0]
    detail = client.get(f"/v1/recipes/{listed['id']}").json()
    assert detail["source"]["url"] == listed["sourceUrl"] and detail["ingredients"]
    assert client.get("/v1/recipes/inesistente").status_code == 404


def test_chains_never_claim_prices_they_do_not_have(client):
    body = client.get("/v1/chains").json()
    assert len(body) == 7
    for chain in body:
        assert chain["stores"] > 150 and chain["products"] > 0 and chain["verifiedPrices"] == 0
        assert chain["capabilities"]["prices"] == "blocked"


def test_stores_near_a_point(client):
    rows = client.get("/v1/stores", params={"lat": 45.4642, "lon": 9.19, "radiusKm": 5, "limit": 200}).json()
    assert rows and [r["distanceKm"] for r in rows] == sorted(r["distanceKm"] for r in rows)
    assert max(r["distanceKm"] for r in rows) <= 5
    only = client.get("/v1/stores", params={"lat": 45.4642, "lon": 9.19, "chain": "esselunga"}).json()
    assert {r["chainId"] for r in only} == {"esselunga"}


@pytest.mark.parametrize("params", [{}, {"cap": "abc"}, {"lat": 45}, {"cap": "20100", "chain": "spar"}, {"lat": 0, "lon": 0}])
def test_stores_reject_bad_input(client, params):
    assert client.get("/v1/stores", params=params).status_code == 422


def test_products_declare_availability(client):
    rows = client.get("/v1/products", params={"ingredient": "burro"}).json()
    assert rows and {r["availability"] for r in rows} == {"declared"} and {r["verifiedOn"] for r in rows} == {None}


def test_old_prices_do_not_count_as_verified(client, database, clean_prices):
    _price(database, "a")
    _price(database, "b", "conad")
    with database.session("service_role") as connection:
        connection.execute("update prices set observed_on = current_date - 91 where source_ref = 'b'")
    state = {c["id"]: (c["verifiedPrices"], c["capabilities"]["prices"], c["capabilities"]["promotions"]) for c in client.get("/v1/chains").json()}
    assert state["lidl"] == (1, "partial", "blocked") and state["conad"] == (0, "blocked", "blocked")


def _price(database, ref, chain="lidl", promo=False, end=None, price=2):
    with database.session("service_role") as connection:
        connection.execute(
            """insert into prices (chain_id, ingredient_id, price, amount, unit, observed_on, is_promo, valid_to, status,
                 source, source_ref) values (%s, 'burro', %s, 250, 'g', current_date - 3, %s, %s, 'verified', 'Prova', %s)""",
            (chain, price, promo, end, ref),
        )


def test_prices_separate_active_expired_and_unknown_offers(client, database, clean_prices):
    _price(database, "a")
    _price(database, "b", "conad", True, "2020-01-01")
    _price(database, "c", "coop", True, "2999-01-01")
    _price(database, "d", "md", True)
    current = {r["chainId"]: r["promoState"] for r in client.get("/v1/prices").json()}
    assert current == {"lidl": "none", "coop": "active", "md": "unknown"}
    everything = client.get("/v1/prices", params={"includeExpired": True}).json()
    assert {r["chainId"]: r["promoState"] for r in everything}["conad"] == "expired"
    assert everything[0]["unitPrice"] == pytest.approx(0.008)


def test_documents_lifecycle(client, make_user):
    _, headers = make_user()
    url = "/v1/me/documents/plan"
    assert client.get(url, headers=headers).status_code == 404
    created = client.put(url, headers=headers, json={"baseRevision": 0, "payload": {"giorni": 7}})
    assert created.status_code == 200 and created.json()["revision"] == 1
    assert created.headers["cache-control"] == "no-store"
    updated = client.put(url, headers=headers, json={"baseRevision": 1, "payload": {"giorni": 5}}).json()
    assert updated["revision"] == 2 and updated["payload"] == {"giorni": 5}


@pytest.mark.parametrize("base", [0, 1, 9])
def test_stale_write_is_a_conflict(client, make_user, base):
    _, headers = make_user()
    url = "/v1/me/documents/profile"
    client.put(url, headers=headers, json={"baseRevision": 0, "payload": {"v": 1}})
    client.put(url, headers=headers, json={"baseRevision": 1, "payload": {"v": 2}})
    answer = client.put(url, headers=headers, json={"baseRevision": base, "payload": {"v": 3}})
    assert answer.status_code == 409 and answer.json()["current"]["payload"] == {"v": 2}
    assert client.get(url, headers=headers).json()["payload"] == {"v": 2}


def test_users_are_isolated(client, make_user):
    (_, anna), (_, bruno) = make_user(), make_user()
    client.put("/v1/me/documents/pantry", headers=anna, json={"baseRevision": 0, "payload": {"di": "anna"}})
    assert client.get("/v1/me/documents/pantry", headers=bruno).status_code == 404
    assert client.get("/v1/me/documents", headers=bruno).json() == []
    conflict = client.put("/v1/me/documents/pantry", headers=bruno, json={"baseRevision": 1, "payload": {}})
    assert conflict.status_code == 409 and conflict.json()["current"] is None


def test_export_and_account_deletion(client, make_user, database_url):
    user_id, headers = make_user()
    client.put("/v1/me/documents/pantry", headers=headers, json={"baseRevision": 0, "payload": {"x": 1}})
    assert [d["kind"] for d in client.get("/v1/me/export", headers=headers).json()["documents"]] == ["pantry"]
    assert client.delete("/v1/me", headers=headers).status_code == 204
    with psycopg.connect(database_url) as connection:
        assert connection.execute("select count(*) from auth.users where id = %s", (user_id,)).fetchone() == (0,)
        assert connection.execute("select count(*) from user_documents where user_id = %s", (user_id,)).fetchone() == (0,)


@pytest.mark.parametrize("claims", [
    {"exp": 1}, {"aud": "anon"}, {"iss": "https://altro.test/auth/v1"}, {"sub": "non-un-uuid"},
])
def test_invalid_claims_are_rejected(client, make_user, claims):
    _, headers = make_user(**claims)
    assert client.get("/v1/me/documents", headers=headers).status_code == 401


def test_forged_tokens_are_rejected(client):
    user = str(uuid.uuid4())
    assert client.get("/v1/me/documents").status_code == 401
    assert client.get("/v1/me/documents", headers={"Authorization": "Bearer x"}).status_code == 401
    assert client.get("/v1/me/documents", headers=bearer(user, secret="x" * 40)).status_code == 401
    unsigned = jwt.encode({"sub": user, "aud": "authenticated", "exp": time.time() + 60}, "", algorithm="none")
    assert client.get("/v1/me/documents", headers={"Authorization": f"Bearer {unsigned}"}).status_code == 401


def test_asymmetric_tokens_use_the_public_key():
    key, user = ec.generate_private_key(ec.SECP256R1()), str(uuid.uuid4())

    class Keys:
        def get_signing_key_from_jwt(self, _):
            return type("Key", (), {"key": key.public_key()})

    verifier = TokenVerifier(Settings(_env_file=None, supabase_url=ISSUER), Keys())
    claims = {"sub": user, "aud": "authenticated", "iss": f"{ISSUER}/auth/v1", "exp": time.time() + 60}
    assert verifier.verify(jwt.encode(claims, key, algorithm="ES256")).id == user
    with pytest.raises(jwt.PyJWTError):  # senza segreto configurato HS256 non è ammesso
        verifier.verify(jwt.encode(claims, "x" * 40, algorithm="HS256"))


def test_login_not_configured(database_url, database):
    with TestClient(create_app(Settings(_env_file=None, database_url=database_url))) as client:
        assert client.get("/v1/me/documents").status_code == 503
        assert client.get("/v1/recipes").status_code == 200


def test_oversized_and_malformed_bodies(client, make_user):
    _, headers = make_user()
    url = "/v1/me/documents/plan"
    assert client.put(url, headers=headers, json={"baseRevision": 0, "payload": {"x": "a" * 600_000}}).status_code == 413
    assert client.put(url, headers=headers, json={"baseRevision": -1, "payload": {}}).status_code == 422
    assert client.put(url, headers=headers, json={"baseRevision": 0, "payload": []}).status_code == 422
    assert client.put(url, headers=headers, content=iter([b"{}"])).status_code == 411
    assert client.put("/v1/me/documents/altro", headers=headers, json={"baseRevision": 0, "payload": {}}).status_code == 422


def test_database_down_gives_a_clear_answer():
    settings = Settings(_env_file=None, database_url="postgresql://nessuno@127.0.0.1:1/x")
    app = create_app(settings)
    app.state.database.pool.timeout = 0.5
    with TestClient(app) as client:
        assert client.get("/health").status_code == 503
        answer = client.get("/v1/recipes")
        assert answer.status_code == 503 and "127.0.0.1" not in answer.text


def test_logs_have_no_personal_data(client, capsys, make_user):
    user_id, headers = make_user()
    client.get("/v1/stores", params={"cap": "20121"})
    client.get("/v1/me/documents", headers=headers)
    output = capsys.readouterr().out
    assert "20121" not in output and user_id not in output and headers["Authorization"][7:] not in output
