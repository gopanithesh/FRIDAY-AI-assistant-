import pytest
import pytest_asyncio
from app.services.llm_orchestrator import llm_orchestrator
from app.core.database import init_db

@pytest_asyncio.fixture(autouse=True)
async def setup_database():
    await init_db()

@pytest.mark.asyncio
async def test_whatsapp_intent_variations():
    # 1. Standard flow from prompt: "FRIDAY, send Rahul a WhatsApp saying I'll be 10 minutes late."
    p1 = llm_orchestrator.detect_action_intent("FRIDAY, send Rahul a WhatsApp saying I'll be 10 minutes late.")
    assert p1 is not None
    assert p1.action_type == "send_whatsapp"
    assert p1.payload["contact"] == "Rahul"
    assert p1.payload["message"] == "I'll be 10 minutes late"
    assert p1.requires_confirmation is True

    # 2. "Tell Rahul on WhatsApp that I'm late."
    p2 = llm_orchestrator.detect_action_intent("Tell Rahul on WhatsApp that I'm late.")
    assert p2 is not None
    assert p2.action_type == "send_whatsapp"
    assert p2.payload["contact"] == "Rahul"
    assert p2.payload["message"] == "I'm late"

    # 3. "WhatsApp Rahul, tell him I'll be there soon."
    p3 = llm_orchestrator.detect_action_intent("WhatsApp Rahul, tell him I'll be there soon.")
    assert p3 is not None
    assert p3.action_type == "send_whatsapp"
    assert p3.payload["contact"] == "Rahul"
    assert p3.payload["message"] == "I'll be there soon"

    # 4. "Can you message Rahul on WhatsApp? I'm running late."
    p4 = llm_orchestrator.detect_action_intent("Can you message Rahul on WhatsApp? I'm running late.")
    assert p4 is not None
    assert p4.action_type == "send_whatsapp"
    assert p4.payload["contact"] == "Rahul"
    assert p4.payload["message"] == "I'm running late"

    # 5. "Send Rahul a WhatsApp saying I'll call him later."
    p5 = llm_orchestrator.detect_action_intent("Send Rahul a WhatsApp saying I'll call him later.")
    assert p5 is not None
    assert p5.action_type == "send_whatsapp"
    assert p5.payload["contact"] == "Rahul"
    assert p5.payload["message"] == "I'll call him later"

    # 6. Direct phone number
    p6 = llm_orchestrator.detect_action_intent("Send a WhatsApp to +1234567890 saying hello")
    assert p6 is not None
    assert p6.action_type == "send_whatsapp"
    assert p6.payload["contact"] == "+1234567890"
    assert p6.payload["phone_number"] == "+1234567890"
    assert p6.payload["message"] == "hello"

@pytest.mark.asyncio
async def test_sms_intent_variations():
    # 1. "Send an SMS to Mom saying I arrived safely"
    p1 = llm_orchestrator.detect_action_intent("Send an SMS to Mom saying I arrived safely")
    assert p1 is not None
    assert p1.action_type == "send_sms"
    assert p1.payload["contact"] == "Mom"
    assert p1.payload["message"] == "I arrived safely"
    assert p1.requires_confirmation is True

    # 2. "Send Mom an SMS saying I arrived safely"
    p2 = llm_orchestrator.detect_action_intent("Send Mom an SMS saying I arrived safely")
    assert p2 is not None
    assert p2.action_type == "send_sms"
    assert p2.payload["contact"] == "Mom"
    assert p2.payload["message"] == "I arrived safely"

    # 3. "Text Sarah that the meeting is rescheduled"
    p3 = llm_orchestrator.detect_action_intent("Text Sarah that the meeting is rescheduled")
    assert p3 is not None
    assert p3.action_type == "send_sms"
    assert p3.payload["contact"] == "Sarah"
    assert p3.payload["message"] == "the meeting is rescheduled"

@pytest.mark.asyncio
async def test_missing_recipient_and_message():
    # Missing recipient
    p_rec = llm_orchestrator.detect_action_intent("Send a WhatsApp saying I'm coming")
    assert p_rec is not None
    assert p_rec.action_type == "send_whatsapp"
    assert p_rec.payload["contact"] == ""
    assert p_rec.payload["message"] == "I'm coming"

    # Missing message
    p_msg = llm_orchestrator.detect_action_intent("WhatsApp Rahul")
    assert p_msg is not None
    assert p_msg.action_type == "send_whatsapp"
    assert p_msg.payload["contact"] == "Rahul"
    assert p_msg.payload["message"] == ""

@pytest.mark.asyncio
async def test_messaging_conversational_false_positives():
    assert llm_orchestrator.detect_action_intent("What is WhatsApp?") is None
    assert llm_orchestrator.detect_action_intent("I use WhatsApp every day.") is None
    assert llm_orchestrator.detect_action_intent("Why is WhatsApp popular?") is None
    assert llm_orchestrator.detect_action_intent("Tell me about WhatsApp.") is None
    assert llm_orchestrator.detect_action_intent("How does SMS work?") is None
    assert llm_orchestrator.detect_action_intent("Tell me about text messages.") is None
    assert llm_orchestrator.detect_action_intent("What does SMS mean?") is None
