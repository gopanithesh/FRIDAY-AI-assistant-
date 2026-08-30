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
async def test_false_positive_conversational_rejection():
    """
    AUDIT REQUIREMENT 3:
    Conversational questions MUST NOT trigger actions.
    """
    # 1. "What is a fire alarm?" -> normal conversation
    p1 = llm_orchestrator.detect_action_intent("What is a fire alarm?")
    assert p1 is None, f"Expected None for 'What is a fire alarm?', got {p1}"

    # 2. "What should I call my new dog?" -> normal conversation
    p2 = llm_orchestrator.detect_action_intent("What should I call my new dog?")
    assert p2 is None, f"Expected None for 'What should I call my new dog?', got {p2}"

    # 3. "How do I open a bank account?" -> normal conversation
    p3 = llm_orchestrator.detect_action_intent("How do I open a bank account?")
    assert p3 is None, f"Expected None for 'How do I open a bank account?', got {p3}"

    # 4. Other general questions
    assert llm_orchestrator.detect_action_intent("Why did the alarm sound?") is None
    assert llm_orchestrator.detect_action_intent("Can you explain how alarms work?") is None
    assert llm_orchestrator.detect_action_intent("Tell me about calendar systems") is None

@pytest.mark.asyncio
async def test_valid_imperative_action_proposals():
    """
    AUDIT REQUIREMENT 3:
    Valid imperative commands must produce accurate structured proposals.
    """
    # 1. "Call DSK" -> make_call
    p_call = llm_orchestrator.detect_action_intent("Call DSK")
    assert p_call is not None
    assert p_call.action_type == "make_call"
    assert p_call.payload["contact"] == "DSK"
    assert p_call.requires_confirmation is True

    # 2. "Set an alarm for 7 PM" -> set_alarm
    p_alarm = llm_orchestrator.detect_action_intent("Set an alarm for 7 PM")
    assert p_alarm is not None
    assert p_alarm.action_type == "set_alarm"
    assert p_alarm.payload["hour"] == 19
    assert p_alarm.payload["minute"] == 0
    assert p_alarm.requires_confirmation is True

    # 3. "Schedule a meeting tomorrow at 4 PM" -> create_event
    p_event = llm_orchestrator.detect_action_intent("Schedule a meeting tomorrow at 4 PM")
    assert p_event is not None
    assert p_event.action_type == "create_event"
    assert p_event.requires_confirmation is True

    # 4. "Remind me in 10 minutes to buy 2 apples" -> create_reminder with title "Buy 2 apples"
    p_reminder = llm_orchestrator.detect_action_intent("Remind me in 10 minutes to buy 2 apples")
    assert p_reminder is not None
    assert p_reminder.action_type == "create_reminder"
    assert "2 apples" in p_reminder.payload["title"].lower()
    assert p_reminder.requires_confirmation is True

    # 5. "Remember that I prefer window seats." -> save_memory
    p_mem = llm_orchestrator.detect_action_intent("Remember that I prefer window seats.")
    assert p_mem is not None
    assert p_mem.action_type == "save_memory"
    assert "prefer window seats" in p_mem.payload["value"].lower()
    assert p_mem.requires_confirmation is True

    # 6. "Forget that I prefer window seats." -> delete_memory
    p_forget = llm_orchestrator.detect_action_intent("Forget that I prefer window seats.")
    assert p_forget is not None
    assert p_forget.action_type == "delete_memory"
    assert "prefer window seats" in p_forget.payload["query"].lower()
    assert p_forget.requires_confirmation is True

@pytest.mark.asyncio
async def test_jwt_refresh_flow():
    """
    AUDIT REQUIREMENT 4 (BUG-HIGH-01):
    Verify that refresh tokens can be exchanged for fresh access tokens via POST /api/v1/auth/refresh.
    """
    unique_email = f"refresh_test_{uuid.uuid4().hex[:8]}@example.com"
    password = "TestPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # 1. Register & get initial tokens
        reg_res = await ac.post("/api/v1/auth/register", json={
            "email": unique_email,
            "password": password
        })
        assert reg_res.status_code == 201
        initial_refresh_token = reg_res.json()["refresh_token"]

        # 2. Call /refresh
        ref_res = await ac.post("/api/v1/auth/refresh", json={
            "refresh_token": initial_refresh_token
        })
        assert ref_res.status_code == 200
        new_tokens = ref_res.json()
        assert "access_token" in new_tokens
        assert "refresh_token" in new_tokens

        # 3. Access protected route with new access token
        me_res = await ac.get("/api/v1/auth/me", headers={"Authorization": f"Bearer {new_tokens['access_token']}"})
        assert me_res.status_code == 200
        assert me_res.json()["email"] == unique_email

@pytest.mark.asyncio
async def test_memory_context_injection_in_stream():
    """
    AUDIT REQUIREMENT 4 (BUG-HIGH-06):
    Verify that memory items passed in ChatRequest are processed without error.
    """
    unique_email = f"memory_user_{uuid.uuid4().hex[:8]}@example.com"
    password = "TestPassword123!"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        login_res = await ac.post("/api/v1/auth/register", json={"email": unique_email, "password": password})
        token = login_res.json()["access_token"]
        headers = {"Authorization": f"Bearer {token}"}

        res = await ac.post("/api/v1/chat/stream", json={
            "message": "What is my dietary preference?",
            "memories": ["User is strictly vegetarian", "User avoids sugar"]
        }, headers=headers)
        assert res.status_code == 200
        assert "event: " in res.text
