import pytest
import pytest_asyncio
import uuid
from httpx import AsyncClient, ASGITransport
from app.main import app
from app.core.database import init_db
from app.services.llm_orchestrator import llm_orchestrator

@pytest_asyncio.fixture(autouse=True)
async def setup_database():
    await init_db()

@pytest.mark.asyncio
async def test_conversation_cross_user_security():
    """
    CRITICAL SECURITY AUDIT:
    Verify that User B cannot read, modify, delete, or stream into User A's conversation.
    """
    user_a_email = f"user_a_{uuid.uuid4().hex[:8]}@test.com"
    user_b_email = f"user_b_{uuid.uuid4().hex[:8]}@test.com"
    password = "TestPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # Register User A and User B
        await ac.post("/api/v1/auth/register", json={"email": user_a_email, "password": password})
        await ac.post("/api/v1/auth/register", json={"email": user_b_email, "password": password})

        # Login User A
        res_a = await ac.post("/api/v1/auth/login", json={"email": user_a_email, "password": password})
        token_a = res_a.json()["access_token"]
        headers_a = {"Authorization": f"Bearer {token_a}"}

        # Login User B
        res_b = await ac.post("/api/v1/auth/login", json={"email": user_b_email, "password": password})
        token_b = res_b.json()["access_token"]
        headers_b = {"Authorization": f"Bearer {token_b}"}

        # User A creates Conversation A
        conv_res = await ac.post("/api/v1/chat/conversations", json={"title": "User A Private Chat"}, headers=headers_a)
        assert conv_res.status_code == 201
        conv_a_id = conv_res.json()["id"]

        # User A sends a message
        msg_res = await ac.post("/api/v1/chat/stream", json={
            "conversation_id": conv_a_id,
            "message": "User A secret message"
        }, headers=headers_a)
        assert msg_res.status_code == 200

        # --- Attack Surface Audit from User B ---

        # 1. User B tries to read messages of Conversation A -> MUST BE 404
        b_read_res = await ac.get(f"/api/v1/chat/conversations/{conv_a_id}/messages", headers=headers_b)
        assert b_read_res.status_code == 404

        # 2. User B tries to rename Conversation A -> MUST BE 404
        b_rename_res = await ac.patch(f"/api/v1/chat/conversations/{conv_a_id}/title", json={"title": "Hacked Title"}, headers=headers_b)
        assert b_rename_res.status_code == 404

        # 3. User B tries to delete Conversation A -> MUST BE 404
        b_delete_res = await ac.delete(f"/api/v1/chat/conversations/{conv_a_id}", headers=headers_b)
        assert b_delete_res.status_code == 404

        # 4. User B tries to inject/stream message into Conversation A -> MUST BE 404
        b_stream_res = await ac.post("/api/v1/chat/stream", json={
            "conversation_id": conv_a_id,
            "message": "User B injected message"
        }, headers=headers_b)
        assert b_stream_res.status_code == 404

        # 5. User B lists conversations -> MUST NOT contain Conversation A
        b_list_res = await ac.get("/api/v1/chat/conversations", headers=headers_b)
        assert b_list_res.status_code == 200
        b_conv_ids = [c["id"] for c in b_list_res.json()]
        assert conv_a_id not in b_conv_ids

@pytest.mark.asyncio
async def test_bounded_context_and_long_conversation_management():
    """
    CONTEXT & TOKEN MANAGEMENT AUDIT:
    Verify that LLMOrchestrator does not grow context indefinitely and respects character budgets.
    """
    # Create 50 turns of dummy conversation history
    long_history = []
    for i in range(50):
        long_history.append({"role": "user", "content": f"Turn {i}: I am asking detail {i} about my travel plan."})
        long_history.append({"role": "assistant", "content": f"Turn {i}: Understood detail {i}."})

    bounded = llm_orchestrator._prepare_bounded_context(long_history)
    assert len(bounded) <= llm_orchestrator.MAX_HISTORY_TURNS
    assert len(bounded) > 0
    # Must contain the most recent turns
    assert any("Turn 49" in m["content"] for m in bounded)

@pytest.mark.asyncio
async def test_database_integrity_and_cascade_deletion():
    """
    DATABASE INTEGRITY AUDIT:
    Verify conversation lifecycle, cascade deletion, and message chronological ordering.
    """
    user_email = f"integrity_user_{uuid.uuid4().hex[:8]}@test.com"
    password = "TestPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        await ac.post("/api/v1/auth/register", json={"email": user_email, "password": password})
        login_res = await ac.post("/api/v1/auth/login", json={"email": user_email, "password": password})
        headers = {"Authorization": f"Bearer {login_res.json()['access_token']}"}

        # Create conversation
        create_res = await ac.post("/api/v1/chat/conversations", json={"title": "Integrity Test Session"}, headers=headers)
        conv_id = create_res.json()["id"]

        # Stream 3 messages
        for i in range(3):
            await ac.post("/api/v1/chat/stream", json={
                "conversation_id": conv_id,
                "message": f"Message sequence number {i}"
            }, headers=headers)

        # Verify messages ordering
        msgs_res = await ac.get(f"/api/v1/chat/conversations/{conv_id}/messages", headers=headers)
        assert msgs_res.status_code == 200
        msgs = msgs_res.json()
        assert len(msgs) == 6  # 3 user messages + 3 assistant responses
        user_msgs = [m for m in msgs if m["role"] == "user"]
        for i, m in enumerate(user_msgs):
            assert m["content"] == f"Message sequence number {i}"

        # Delete conversation
        del_res = await ac.delete(f"/api/v1/chat/conversations/{conv_id}", headers=headers)
        assert del_res.status_code == 204

        # Messages must be gone / 404
        get_res = await ac.get(f"/api/v1/chat/conversations/{conv_id}/messages", headers=headers)
        assert get_res.status_code == 404
