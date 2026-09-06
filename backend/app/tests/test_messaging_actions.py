import pytest
import pytest_asyncio
from app.services.llm_orchestrator import llm_orchestrator
from app.core.database import init_db

@pytest_asyncio.fixture(autouse=True)
async def setup_database():
    await init_db()

@pytest.mark.asyncio
async def test_whatsapp_intent_detection():
    # 1. Full phrase with saying
    p1 = llm_orchestrator.detect_action_intent("Send a WhatsApp message to Alex saying I will be 10 minutes late")
    assert p1 is not None
    assert p1.action_type == "send_whatsapp"
    assert p1.payload["contact"] == "Alex"
    assert p1.payload["message"] == "I will be 10 minutes late"
    assert p1.requires_confirmation is True

    # 2. Short form
    p2 = llm_orchestrator.detect_action_intent("WhatsApp John saying I am on my way")
    assert p2 is not None
    assert p2.action_type == "send_whatsapp"
    assert p2.payload["contact"] == "John"
    assert p2.payload["message"] == "I am on my way"

    # 3. Direct phone number
    p3 = llm_orchestrator.detect_action_intent("Send a WhatsApp to +1234567890 saying hello")
    assert p3 is not None
    assert p3.action_type == "send_whatsapp"
    assert p3.payload["contact"] == "+1234567890"
    assert p3.payload["phone_number"] == "+1234567890"
    assert p3.payload["message"] == "hello"

@pytest.mark.asyncio
async def test_sms_intent_detection():
    # 1. Full SMS phrase
    p1 = llm_orchestrator.detect_action_intent("Send an SMS to Mom saying I arrived safely")
    assert p1 is not None
    assert p1.action_type == "send_sms"
    assert p1.payload["contact"] == "Mom"
    assert p1.payload["message"] == "I arrived safely"
    assert p1.requires_confirmation is True

    # 2. Text verb
    p2 = llm_orchestrator.detect_action_intent("Text Sarah that the meeting is rescheduled")
    assert p2 is not None
    assert p2.action_type == "send_sms"
    assert p2.payload["contact"] == "Sarah"
    assert p2.payload["message"] == "the meeting is rescheduled"

@pytest.mark.asyncio
async def test_messaging_conversational_false_positives():
    assert llm_orchestrator.detect_action_intent("What is WhatsApp?") is None
    assert llm_orchestrator.detect_action_intent("How does SMS work?") is None
    assert llm_orchestrator.detect_action_intent("Tell me about text messages") is None
