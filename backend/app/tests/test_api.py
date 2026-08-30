import pytest
import pytest_asyncio
import uuid
from httpx import AsyncClient, ASGITransport
from app.main import app
from app.core.database import init_db

@pytest_asyncio.fixture(autouse=True)
async def setup_database():
    await init_db()

@pytest.mark.asyncio
async def test_health():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        response = await ac.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "ok"

@pytest.mark.asyncio
async def test_auth_and_chat_flow():
    unique_email = f"user_{uuid.uuid4().hex[:8]}@example.com"
    password = "SecretPassword123!"
    
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # Register
        reg_res = await ac.post("/api/v1/auth/register", json={
            "email": unique_email,
            "password": password,
            "locale": "en-US",
            "timezone": "UTC"
        })
        assert reg_res.status_code == 201
        tokens = reg_res.json()
        assert "access_token" in tokens
        assert "refresh_token" in tokens

        # Login
        login_res = await ac.post("/api/v1/auth/login", json={
            "email": unique_email,
            "password": password
        })
        assert login_res.status_code == 200
        access_token = login_res.json()["access_token"]
        assert access_token

        # Get Profile /me
        headers = {"Authorization": f"Bearer {access_token}"}
        me_res = await ac.get("/api/v1/auth/me", headers=headers)
        assert me_res.status_code == 200
        assert me_res.json()["email"] == unique_email

        # Stream Chat
        chat_res = await ac.post("/api/v1/chat/stream", json={
            "message": "Remind me tomorrow at 8 AM to call Mom",
            "locale": "en-US",
            "timezone": "UTC"
        }, headers=headers)
        assert chat_res.status_code == 200
        assert "text/event-stream" in chat_res.headers["content-type"]
        assert "action_proposal" in chat_res.text

@pytest.mark.asyncio
async def test_invalid_login_rejection():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        res = await ac.post("/api/v1/auth/login", json={
            "email": "nonexistent@example.com",
            "password": "WrongPassword!"
        })
        assert res.status_code == 401

@pytest.mark.asyncio
async def test_unauthenticated_protected_endpoint():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        res = await ac.get("/api/v1/auth/me")
        assert res.status_code == 401

@pytest.mark.asyncio
async def test_conversation_crud_and_multi_turn_history():
    unique_email = f"conv_user_{uuid.uuid4().hex[:8]}@example.com"
    password = "SecretPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # Register & login
        await ac.post("/api/v1/auth/register", json={
            "email": unique_email,
            "password": password,
            "locale": "en-US",
            "timezone": "UTC"
        })
        login_res = await ac.post("/api/v1/auth/login", json={"email": unique_email, "password": password})
        token = login_res.json()["access_token"]
        headers = {"Authorization": f"Bearer {token}"}

        # 1. Create a conversation session
        create_res = await ac.post("/api/v1/chat/conversations", json={"title": "Trip Planning"}, headers=headers)
        assert create_res.status_code == 201
        conv_id = create_res.json()["id"]
        assert create_res.json()["title"] == "Trip Planning"

        # 2. Turn 1: User mentions traveling to Manali
        t1_res = await ac.post("/api/v1/chat/stream", json={
            "conversation_id": conv_id,
            "message": "I'm travelling to Manali next month for vacation."
        }, headers=headers)
        assert t1_res.status_code == 200
        assert "event: " in t1_res.text

        # 3. Turn 2: User asks for a hotel using pronoun "there" (multi-turn context resolution)
        t2_res = await ac.post("/api/v1/chat/stream", json={
            "conversation_id": conv_id,
            "message": "Suggest a hotel there."
        }, headers=headers)
        assert t2_res.status_code == 200
        assert "event: " in t2_res.text

        # 4. Fetch conversation messages
        msgs_res = await ac.get(f"/api/v1/chat/conversations/{conv_id}/messages", headers=headers)
        assert msgs_res.status_code == 200
        messages = msgs_res.json()
        assert len(messages) >= 2  # user and assistant messages persisted

        # 5. Update title
        title_res = await ac.patch(f"/api/v1/chat/conversations/{conv_id}/title", json={"title": "Manali Vacation 2026"}, headers=headers)
        assert title_res.status_code == 200
        assert title_res.json()["title"] == "Manali Vacation 2026"

        # 6. List conversations
        list_res = await ac.get("/api/v1/chat/conversations", headers=headers)
        assert list_res.status_code == 200
        assert any(c["id"] == conv_id for c in list_res.json())

        # 7. Delete conversation
        del_res = await ac.delete(f"/api/v1/chat/conversations/{conv_id}", headers=headers)
        assert del_res.status_code == 204

        # 8. Verify deleted
        msgs_deleted_res = await ac.get(f"/api/v1/chat/conversations/{conv_id}/messages", headers=headers)
        assert msgs_deleted_res.status_code == 404
