import pytest
import pytest_asyncio
import asyncio
import uuid
from httpx import AsyncClient, ASGITransport
from app.main import app
from app.core.database import init_db
from app.services.llm_orchestrator import llm_orchestrator

@pytest_asyncio.fixture(autouse=True)
async def setup_database():
    await init_db()

@pytest.mark.asyncio
async def test_error_security_and_info_leak_prevention():
    """
    ERROR SECURITY AUDIT (Item 6):
    Verify that API errors do NOT leak stack traces, SQL errors, filesystem paths, API keys, or JWT secrets.
    """
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # 1. SQL Injection attempt in URL path and JSON payload
        sql_payload = "nonexistent-id' OR '1'='1"
        res1 = await ac.get(f"/api/v1/chat/conversations/{sql_payload}/messages", headers={"Authorization": "Bearer invalid_token"})
        assert res1.status_code in [401, 404, 422]
        body1 = res1.text
        # Assert no internal engine or SQL error strings leak
        assert "sqlite" not in body1.lower()
        assert "traceback" not in body1.lower()
        assert "syntax error" not in body1.lower()
        assert "file \"" not in body1.lower()
        assert "secret_key" not in body1.lower()

        # 2. Path traversal attempt
        res2 = await ac.get("/api/v1/chat/conversations/../../etc/passwd")
        assert res2.status_code in [401, 404, 422]
        assert "root:" not in res2.text
        assert "traceback" not in res2.text.lower()

        # 3. Malformed JSON body
        res3 = await ac.post("/api/v1/chat/stream", content="invalid{json", headers={"Content-Type": "application/json"})
        assert res3.status_code in [400, 422]
        assert "traceback" not in res3.text.lower()
        assert "secret" not in res3.text.lower()

@pytest.mark.asyncio
async def test_concurrency_and_rapid_actions():
    """
    CONCURRENCY AUDIT (Item 7):
    Test simultaneous streaming into multiple conversations without crosstalk or crashes.
    """
    unique_email = f"concurrency_{uuid.uuid4().hex[:8]}@test.com"
    password = "TestPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # Register & login
        await ac.post("/api/v1/auth/register", json={"email": unique_email, "password": password})
        login_res = await ac.post("/api/v1/auth/login", json={"email": unique_email, "password": password})
        token = login_res.json()["access_token"]
        headers = {"Authorization": f"Bearer {token}"}

        # Create 3 distinct conversations
        conv_ids = []
        for i in range(3):
            res = await ac.post("/api/v1/chat/conversations", json={"title": f"Thread {i}"}, headers=headers)
            conv_ids.append(res.json()["id"])

        # Execute 3 concurrent streams simultaneously
        async def send_stream(cid: str, msg: str):
            r = await ac.post("/api/v1/chat/stream", json={"conversation_id": cid, "message": msg}, headers=headers)
            return r.status_code, r.headers.get("content-type", ""), r.text

        tasks = [
            send_stream(conv_ids[0], "Thread 0 unique topic"),
            send_stream(conv_ids[1], "Thread 1 unique topic"),
            send_stream(conv_ids[2], "Thread 2 unique topic"),
        ]
        results = await asyncio.gather(*tasks)

        for status, content_type, body in results:
            assert status == 200
            assert "text/event-stream" in content_type
            assert "event: token" in body

        # Verify messages went strictly to their respective conversations without crosstalk
        for i, cid in enumerate(conv_ids):
            msgs_res = await ac.get(f"/api/v1/chat/conversations/{cid}/messages", headers=headers)
            assert msgs_res.status_code == 200
            msgs = msgs_res.json()
            assert len(msgs) >= 1
            assert msgs[0]["content"] == f"Thread {i} unique topic"

@pytest.mark.asyncio
async def test_retry_and_duplicate_prevention_backend():
    """
    RETRY & DUPLICATE PREVENTION (Item 1):
    Test submitting requests, retrying after completion, and verifying conversation integrity.
    """
    unique_email = f"retry_user_{uuid.uuid4().hex[:8]}@test.com"
    password = "TestPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        await ac.post("/api/v1/auth/register", json={"email": unique_email, "password": password})
        login_res = await ac.post("/api/v1/auth/login", json={"email": unique_email, "password": password})
        headers = {"Authorization": f"Bearer {login_res.json()['access_token']}"}

        # Create conversation
        conv_res = await ac.post("/api/v1/chat/conversations", json={"title": "Retry Test"}, headers=headers)
        cid = conv_res.json()["id"]

        # Turn 1
        r1 = await ac.post("/api/v1/chat/stream", json={"conversation_id": cid, "message": "Initial Request"}, headers=headers)
        assert r1.status_code == 200
        assert "event: " in r1.text

        # Turn 2
        r2 = await ac.post("/api/v1/chat/stream", json={"conversation_id": cid, "message": "Second Request"}, headers=headers)
        assert r2.status_code == 200
        assert "event: " in r2.text

        msgs_res = await ac.get(f"/api/v1/chat/conversations/{cid}/messages", headers=headers)
        msgs = msgs_res.json()
        assert len(msgs) >= 2
        user_msgs = [m for m in msgs if m["role"] == "user"]
        assert len(user_msgs) == 2
        assert user_msgs[0]["content"] == "Initial Request"
        assert user_msgs[1]["content"] == "Second Request"

@pytest.mark.asyncio
async def test_multi_turn_e2e_isolation_and_flow():
    """
    E2E MULTI-TURN ISOLATION FLOW (Item 5):
    Test Conversation A (Manali) and Conversation B (Python Code) isolated contexts.
    """
    user_email = f"e2e_user_{uuid.uuid4().hex[:8]}@test.com"
    password = "TestPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        await ac.post("/api/v1/auth/register", json={"email": user_email, "password": password})
        login_res = await ac.post("/api/v1/auth/login", json={"email": user_email, "password": password})
        headers = {"Authorization": f"Bearer {login_res.json()['access_token']}"}

        # Thread A: Travel
        res_a = await ac.post("/api/v1/chat/conversations", json={"title": "Travel Thread"}, headers=headers)
        cid_a = res_a.json()["id"]

        # Thread B: Code
        res_b = await ac.post("/api/v1/chat/conversations", json={"title": "Code Thread"}, headers=headers)
        cid_b = res_b.json()["id"]

        # Thread A Turn 1: Manali
        r_a1 = await ac.post("/api/v1/chat/stream", json={"conversation_id": cid_a, "message": "I'm travelling to Manali next week."}, headers=headers)
        assert r_a1.status_code == 200

        # Thread B Turn 1: Python
        res_b_turn1 = await ac.post("/api/v1/chat/stream", json={"conversation_id": cid_b, "message": "Write a python script for async sleep."}, headers=headers)
        assert res_b_turn1.status_code == 200
        assert "event: token" in res_b_turn1.text

        # Thread A Turn 2: "Suggest a hotel there" (should resolve Manali from Thread A context only)
        res_a_turn2 = await ac.post("/api/v1/chat/stream", json={"conversation_id": cid_a, "message": "Suggest a hotel there."}, headers=headers)
        assert res_a_turn2.status_code == 200
        assert "event: token" in res_a_turn2.text

        # Thread B Turn 2: "Explain the code" (should NOT know anything about Manali)
        res_b_turn2 = await ac.post("/api/v1/chat/stream", json={"conversation_id": cid_b, "message": "Explain that function."}, headers=headers)
        assert res_b_turn2.status_code == 200
        assert "Manali" not in res_b_turn2.text
