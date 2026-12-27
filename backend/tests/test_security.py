"""Row Level Security verificate direttamente su PostgreSQL, senza passare dall'API."""

import uuid

import psycopg
import pytest

PUBLIC = ["chains", "stores", "catalog_versions", "ingredients", "recipes", "products", "product_chains", "prices", "sync_runs"]


def test_every_table_has_rls(database_url):
    with psycopg.connect(database_url) as connection:
        rows = connection.execute(
            "select relname, relrowsecurity from pg_class where relnamespace = 'public'::regnamespace and relkind = 'r'",
        ).fetchall()
    assert {name for name, _ in rows} == {*PUBLIC, "user_documents"} and all(enabled for _, enabled in rows)


@pytest.mark.parametrize("table", PUBLIC)
@pytest.mark.parametrize("role", ["anon", "authenticated"])
def test_public_tables_are_read_only(database, table, role):
    user = str(uuid.uuid4()) if role == "authenticated" else None
    with database.session(role, user) as connection:
        connection.execute(f"select * from {table} limit 1")
    with pytest.raises(psycopg.errors.InsufficientPrivilege), database.session(role, user) as connection:
        connection.execute(f"delete from {table}")


def test_anonymous_cannot_read_documents(database):
    with pytest.raises(psycopg.errors.InsufficientPrivilege), database.session("anon") as connection:
        connection.execute("select * from user_documents")
    with pytest.raises(psycopg.errors.InsufficientPrivilege), database.session("anon") as connection:
        connection.execute("select public.delete_own_account()")


def test_user_cannot_write_for_someone_else(database, make_user):
    (anna, _), (bruno, _) = make_user(), make_user()
    with pytest.raises(psycopg.errors.InsufficientPrivilege), database.session("authenticated", anna) as connection:
        connection.execute("insert into user_documents (user_id, kind, payload) values (%s, 'plan', '{}')", (bruno,))
    with database.session("authenticated", bruno) as connection:
        connection.execute("insert into user_documents (user_id, kind, payload) values (%s, 'plan', '{}')", (bruno,))
    with database.session("authenticated", anna) as connection:
        assert connection.execute("select * from user_documents").fetchall() == []
        assert connection.execute("update user_documents set payload = '{\"x\": 1}'").rowcount == 0
        assert connection.execute("delete from user_documents").rowcount == 0


def test_role_does_not_leak_between_sessions(database, make_user):
    anna, _ = make_user()
    with database.session("authenticated", anna) as connection:
        assert str(connection.execute("select auth.uid() u").fetchone()["u"]) == anna
    with database.session("service_role") as connection:
        assert connection.execute("select auth.uid() u").fetchone()["u"] is None


@pytest.mark.parametrize(("role", "user"), [("authenticated", None), ("anon", str(uuid.uuid4()))])
def test_session_requires_coherent_identity(database, role, user):
    with pytest.raises(ValueError, match="authenticated"), database.session(role, user):
        pass


def test_verified_availability_needs_a_date(database):
    with pytest.raises(psycopg.errors.CheckViolation), database.session("service_role") as connection:
        connection.execute("update product_chains set availability = 'verified'")
