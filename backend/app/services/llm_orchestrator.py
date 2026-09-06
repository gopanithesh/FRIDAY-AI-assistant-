import asyncio
import json
import re
import ssl
import time
import urllib.request
import uuid
from datetime import datetime, timedelta
from typing import AsyncGenerator, Dict, Any, List, Optional, Tuple
from app.core.config import settings
from app.schemas.chat import ActionProposalPayload

class LLMOrchestrator:
    """
    LLM Orchestrator Service (FRIDAY Central Action Router & Intelligence Engine).
    
    Routes natural language commands to 6 deterministic structured actions:
    1. set_alarm
    2. create_reminder
    3. create_event
    4. lookup_contact
    5. make_call
    6. open_app
    
    Strictly separates conversational/knowledge inquiries from imperative native actions.
    """

    MAX_HISTORY_TURNS = 10
    MAX_HISTORY_CHARS = 4000
    NVIDIA_API_URL = "https://integrate.api.nvidia.com/v1/chat/completions"
    MODEL_NAME = "openai/gpt-oss-20b"

    QUESTION_WORDS = (
        "what ", "why ", "how ", "who ", "whom ", "whose ", "where ", "when ",
        "is ", "are ", "was ", "were ", "can you explain", "tell me about",
        "explain ", "describe ", "define ", "give me ", "which ", "do you know"
    )

    NON_APP_PHRASES = {
        "a bank account", "an account", "the door", "a door", "the window",
        "a window", "my eyes", "a file", "up", "a website", "a tab", "business"
    }

    def _prepare_bounded_context(self, history: Optional[List[Dict[str, str]]]) -> List[Dict[str, str]]:
        if not history:
            return []
        
        recent_turns = history[-self.MAX_HISTORY_TURNS:]
        messages = []
        total_chars = 0

        for turn in reversed(recent_turns):
            content = turn.get("content", "").strip()
            role = turn.get("role", "user")
            if role not in ("user", "assistant", "system"):
                role = "user"
            
            if total_chars + len(content) > self.MAX_HISTORY_CHARS:
                break
            
            messages.insert(0, {"role": role, "content": content})
            total_chars += len(content)

        return messages

    def _stream_nvidia_llm_sync(self, messages: List[Dict[str, str]]):
        api_key = settings.NVIDIA_API_KEY
        if not api_key or api_key.startswith("mock_"):
            return

        ctx = ssl.create_default_context()
        payload = {
            "model": self.MODEL_NAME,
            "messages": messages,
            "max_tokens": 512,
            "temperature": 0.7,
            "stream": True
        }
        
        req = urllib.request.Request(
            self.NVIDIA_API_URL,
            data=json.dumps(payload).encode("utf-8"),
            headers={
                "Content-Type": "application/json",
                "Authorization": f"Bearer {api_key}"
            }
        )
        
        with urllib.request.urlopen(req, context=ctx, timeout=20) as resp:
            for line in resp:
                line_str = line.decode("utf-8").strip()
                if line_str.startswith("data: ") and line_str != "data: [DONE]":
                    try:
                        data = json.loads(line_str[6:])
                        delta = data["choices"][0]["delta"].get("content", "")
                        if delta:
                            yield delta
                    except Exception:
                        pass

    def _parse_time_components(self, text: str) -> Tuple[int, int, int]:
        """Returns (hour, minute, timestamp_millis)."""
        now_millis = int(time.time() * 1000)
        now_dt = datetime.now()
        lower = text.lower()

        # 1. Relative minutes: "in 2 minutes", "in 10 min", "in 30 mins"
        min_match = re.search(r"\bin\s+(\d+)\s*(?:min|minute|minutes|m\b)", lower)
        if min_match:
            mins = int(min_match.group(1))
            target_dt = now_dt + timedelta(minutes=mins)
            return target_dt.hour, target_dt.minute, int(target_dt.timestamp() * 1000)

        # 2. Relative seconds: "in 30 seconds"
        sec_match = re.search(r"\bin\s+(\d+)\s*(?:sec|second|seconds|s\b)", lower)
        if sec_match:
            secs = int(sec_match.group(1))
            target_dt = now_dt + timedelta(seconds=secs)
            return target_dt.hour, target_dt.minute, int(target_dt.timestamp() * 1000)

        # 3. Relative hours: "in 2 hours", "in 1 hr"
        hr_match = re.search(r"\bin\s+(\d+)\s*(?:hour|hours|hr|hrs|h\b)", lower)
        if hr_match:
            hrs = int(hr_match.group(1))
            target_dt = now_dt + timedelta(hours=hrs)
            return target_dt.hour, target_dt.minute, int(target_dt.timestamp() * 1000)

        base_day = now_dt
        if "tomorrow" in lower:
            base_day = now_dt + timedelta(days=1)

        # 4. Explicit time with colon: "10:50 pm", "7:30 am", "10:50", "at 6:30"
        colon_match = re.search(r"(\d{1,2}):(\d{2})\s*(am|pm)?", lower)
        if colon_match:
            hr = int(colon_match.group(1))
            minute = int(colon_match.group(2))
            ampm = colon_match.group(3)
            if ampm == "pm" and hr < 12:
                hr += 12
            elif ampm == "am" and hr == 12:
                hr = 0
            
            try:
                target_dt = base_day.replace(hour=hr, minute=minute, second=0, microsecond=0)
                if target_dt <= now_dt and "tomorrow" not in lower:
                    target_dt += timedelta(days=1)
                return hr, minute, int(target_dt.timestamp() * 1000)
            except Exception:
                pass

        # 5. Explicit hour with am/pm: "10 pm", "7 am", "for 8 pm", "at 7 pm"
        ampm_match = re.search(r"(?:at|for)?\s*(\d{1,2})\s*(am|pm)\b", lower)
        if ampm_match:
            hr = int(ampm_match.group(1))
            minute = 0
            ampm = ampm_match.group(2)
            if ampm == "pm" and hr < 12:
                hr += 12
            elif ampm == "am" and hr == 12:
                hr = 0
            
            try:
                target_dt = base_day.replace(hour=hr, minute=minute, second=0, microsecond=0)
                if target_dt <= now_dt and "tomorrow" not in lower:
                    target_dt += timedelta(days=1)
                return hr, minute, int(target_dt.timestamp() * 1000)
            except Exception:
                pass

        # 6. Fallback time matcher
        time_match = re.search(r"(?:at|for)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b", lower)
        if time_match:
            hr = int(time_match.group(1))
            minute = int(time_match.group(2)) if time_match.group(2) else 0
            ampm = time_match.group(3)
            if ampm == "pm" and hr < 12:
                hr += 12
            elif ampm == "am" and hr == 12:
                hr = 0
            
            try:
                target_dt = base_day.replace(hour=hr, minute=minute, second=0, microsecond=0)
                if target_dt <= now_dt and "tomorrow" not in lower:
                    target_dt += timedelta(days=1)
                return hr, minute, int(target_dt.timestamp() * 1000)
            except Exception:
                pass

        # Default: 7:00 AM tomorrow
        default_dt = (now_dt + timedelta(days=1)).replace(hour=7, minute=0, second=0, microsecond=0)
        return 7, 0, int(default_dt.timestamp() * 1000)

    def detect_action_intent(self, message: str) -> Optional[ActionProposalPayload]:
        """
        Deterministic, hardened intent classifier.
        Guarantees that conversational questions ("What is a fire alarm?", "What should I call my new dog?")
        are NEVER routed to actions, while imperative commands ("Set an alarm for 7 PM", "Call DSK")
        are parsed accurately.
        """
        raw = message.strip()
        raw = re.sub(r"^(?:friday|hey friday|ok friday|okay friday)[,\s]+", "", raw, flags=re.IGNORECASE).strip()
        msg_lower = raw.lower()

        # -------------------------------------------------------------
        # 0. Conversational Question Filter
        # -------------------------------------------------------------
        if any(msg_lower.startswith(qw) for qw in self.QUESTION_WORDS):
            # Exception: explicit contact lookup question "What is the phone number of X"
            if re.search(r"^(?:what\s+is\s+|get\s+)?(?:the\s+)?phone\s+number\s+of\s+(.+)$", msg_lower):
                pass
            else:
                return None

        if msg_lower.endswith("?") and not re.search(r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:set|call|open|launch|schedule|remind|send|text|whatsapp|message)", msg_lower):
            return None

        # -------------------------------------------------------------
        # 1. SET ALARM (set_alarm)
        # -------------------------------------------------------------
        alarm_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:set|turn\s+on|add|create)\s+(?:an?\s+)?(?:system\s+)?alarm(?:\s+(?:for|at|called|to).*)?$",
            msg_lower
        ) or re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?wake\s+me(?:\s+up)?\s+(?:at|for|in|tomorrow).*",
            msg_lower
        ) or re.search(
            r"^alarm\s+(?:for|at)\s+.*",
            msg_lower
        )

        if alarm_match and "remind" not in msg_lower and "calendar" not in msg_lower and "event" not in msg_lower:
            hour, minute, target_millis = self._parse_time_components(raw)
            ampm = "PM" if hour >= 12 else "AM"
            display_hr = 12 if hour % 12 == 0 else hour % 12
            display_time = f"{display_hr}:{minute:02d} {ampm}"
            
            label = "Alarm"
            for marker in ["called", "named", "for"]:
                if marker in msg_lower and "wake" not in marker:
                    parts = raw.split(marker, 1)
                    if len(parts) > 1 and not re.search(r"^\s*\d", parts[1]):
                        label = parts[1].strip().capitalize()
                        break

            action_id = str(uuid.uuid4())
            return ActionProposalPayload(
                action_id=action_id,
                action_type="set_alarm",
                title=f"Set alarm for {display_time}",
                summary=f"Set system alarm at {display_time} ({label})",
                requires_confirmation=True,
                payload={
                    "hour": hour,
                    "minute": minute,
                    "time": display_time,
                    "timestamp": str(target_millis),
                    "label": label
                },
                account_or_target="Native Android Clock & AlarmManager",
                side_effects=["Registers exact system alarm with heads-up wake alert"]
            )

        # -------------------------------------------------------------
        # 2. MAKE PHONE CALL (make_call)
        # -------------------------------------------------------------
        call_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:make\s+a\s+call\s+to|call|phone|dial)\s+([^?]+)$",
            msg_lower
        )
        if call_match:
            target = call_match.group(1).strip()
            # Guard against conversational queries like "call my dog...", "call it a day"
            if not target.startswith(("it ", "this ", "that ", "my dog", "my new dog", "a day", "off")):
                # Extract original case target from raw
                orig_target = raw[raw.lower().find(target):raw.lower().find(target) + len(target)].strip().rstrip(".?!")
                action_id = str(uuid.uuid4())
                return ActionProposalPayload(
                    action_id=action_id,
                    action_type="make_call",
                    title=f"Call {orig_target}",
                    summary=f"Place phone call to contact '{orig_target}'",
                    requires_confirmation=True,
                    payload={
                        "contact": orig_target,
                        "query": orig_target,
                        "phone_number": orig_target if re.match(r"^\+?[\d\s\-()]+$", orig_target) else ""
                    },
                    account_or_target="Android Telephony Service (CALL_PHONE)",
                    side_effects=["Initiates native phone call via device dialer/telephony"]
                )

        # -------------------------------------------------------------
        # 3. OPEN / LAUNCH APP (open_app) - Immediate auto-execution
        # -------------------------------------------------------------
        app_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:open|launch|start)\s+(?:the\s+)?(?:app\s+)?([a-zA-Z0-9\s]+)$",
            msg_lower
        ) or re.search(
            r"^(?:open\s+)?(youtube|spotify|maps|google\s+maps|chrome|google\s+chrome|whatsapp|gmail|calculator|camera|settings|clock)$",
            msg_lower
        )
        if app_match:
            target = app_match.group(1).strip()
            if target not in self.NON_APP_PHRASES and not target.startswith(("a ", "an ", "the door", "my ")):
                orig_target = raw[raw.lower().find(target):raw.lower().find(target) + len(target)].strip().rstrip(".?!")
                if not orig_target:
                    orig_target = target.capitalize()
                action_id = str(uuid.uuid4())
                return ActionProposalPayload(
                    action_id=action_id,
                    action_type="open_app",
                    title=f"Open {orig_target}",
                    summary=f"Launch application '{orig_target}' on this device",
                    requires_confirmation=False,
                    payload={
                        "app_name": orig_target,
                        "package_name": orig_target.lower()
                    },
                    account_or_target="Android PackageManager (Installed Applications)",
                    side_effects=["Verifies installed package and brings app to foreground"]
                )

        # -------------------------------------------------------------
        # 3.5 SEND WHATSAPP MESSAGE (send_whatsapp)
        # -------------------------------------------------------------
        if not msg_lower.startswith(("open ", "launch ", "start ")) and msg_lower != "whatsapp":
            normalized_wa = re.sub(r"\?\s*", " ", msg_lower).strip()
            wa_patterns = [
                # 1. Send [contact] a whatsapp saying/that/message/: [body]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(.+?)\s+a\s+whatsapp(?:\s+message)?(?:\s+(?:saying|that|with\s+message|message|to)\s+|\s*[:,-]\s*)(.+)$",
                # 2. Send (a )?whatsapp (message )?(to )?[contact] saying/that/message/: [body]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(?:a\s+)?whatsapp(?:\s+message)?\s+(?:to\s+)?(.+?)(?:\s+(?:saying|that|with\s+message|message|to)\s+|\s*[:,-]\s*)(.+)$",
                # 3. Tell/Message [contact] on whatsapp that/saying/tell him/: [body]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:tell|message)\s+(.+?)\s+on\s+whatsapp(?:\s+(?:that|saying|to|tell\s+him|tell\s+her)\s+|\s*[:,-]\s*|\s+)(.+)$",
                # 4. WhatsApp [contact], tell him/saying [body]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?whatsapp\s+(.+?)(?:,\s*(?:tell\s+him|tell\s+her|saying|that)\s+|\s+(?:saying|that|with\s+message|to)\s+|\s*[:,-]\s*)(.+)$",
                # 5. Send a whatsapp saying [body] (missing recipient)
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(?:a\s+)?whatsapp(?:\s+message)?\s+(?:saying|that|with\s+message)\s+(.+)$",
                # 6. Short: whatsapp [contact]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?whatsapp\s+([a-zA-Z0-9+\s]+)$",
                # 7. Short: send a whatsapp to [contact]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(?:a\s+)?whatsapp(?:\s+message)?\s+(?:to\s+)?([a-zA-Z0-9+\s]+)$"
            ]
            for pat in wa_patterns:
                wa_match = re.search(pat, normalized_wa)
                if wa_match:
                    groups = wa_match.groups()
                    if len(groups) == 1:
                        if "saying" in pat or "that" in pat:
                            contact = ""
                            msg_body = groups[0].strip()
                        else:
                            contact = groups[0].strip()
                            msg_body = ""
                    else:
                        contact = groups[0].strip()
                        msg_body = groups[1].strip() if groups[1] else ""

                    if contact in ("saying", "that", "message", "a message", "the message"):
                        msg_body = f"{contact} {msg_body}".strip()
                        contact = ""

                    orig_contact = ""
                    if contact and not contact.startswith(("a ", "an ", "the ")):
                        c_idx = raw.lower().find(contact)
                        orig_contact = raw[c_idx:c_idx + len(contact)].strip().rstrip(".?!") if c_idx != -1 else contact.capitalize()
                        if not orig_contact:
                            orig_contact = contact.capitalize()

                    orig_body = ""
                    if msg_body:
                        body_idx = raw.lower().find(msg_body)
                        if body_idx != -1:
                            orig_body = raw[body_idx:body_idx + len(msg_body)].strip().rstrip(".?!")
                        else:
                            orig_body = msg_body

                    action_id = str(uuid.uuid4())
                    title = f"WhatsApp {orig_contact}" if orig_contact else "WhatsApp (Specify Recipient)"
                    summary = f"Send WhatsApp to '{orig_contact}': \"{orig_body or 'Open chat'}\"" if orig_contact else f"Send WhatsApp: \"{orig_body}\" (Recipient needed)"
                    return ActionProposalPayload(
                        action_id=action_id,
                        action_type="send_whatsapp",
                        title=title,
                        summary=summary,
                        requires_confirmation=True,
                        payload={
                            "contact": orig_contact,
                            "phone_number": orig_contact if re.match(r"^\+?[\d\s\-()]+$", orig_contact) else "",
                            "message": orig_body
                        },
                        account_or_target="WhatsApp Messenger (api.whatsapp.com)",
                        side_effects=["Resolves contact phone number and launches WhatsApp with pre-filled message (Tap Send to deliver)"]
                    )

        # -------------------------------------------------------------
        # 3.6 SEND SMS / TEXT MESSAGE (send_sms)
        # -------------------------------------------------------------
        if not msg_lower.startswith(("open ", "launch ", "start ")) and msg_lower not in ("text", "sms"):
            normalized_sms = re.sub(r"\?\s*", " ", msg_lower).strip()
            sms_patterns = [
                # 1. Send (an )?sms/text (message )?(to )?[contact] saying/that/message/: [body]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(?:an?\s+)?(?:sms|text)(?:\s+message)?\s+(?:to\s+)?(.+?)(?:\s+(?:saying|that|with\s+message|message|to)\s+|\s*[:,-]\s*)(.+)$",
                # 2. Send [contact] an sms/text saying/that/message/: [body]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(.+?)\s+(?:an?\s+)?(?:sms|text)(?:\s+message)?(?:\s+(?:saying|that|with\s+message|message|to)\s+|\s*[:,-]\s*)(.+)$",
                # 3. Text [contact] saying/that/to/: [body]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?text\s+(.+?)(?:\s+(?:saying|that|with\s+message|to)\s+|\s*[:,-]\s*)(.+)$",
                # 4. Send an sms/text saying [body] (missing recipient)
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(?:an?\s+)?(?:sms|text)(?:\s+message)?\s+(?:saying|that|with\s+message)\s+(.+)$",
                # 5. Short: text [contact]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?text\s+([a-zA-Z0-9+\s]+)$",
                # 6. Short: send an sms to [contact]
                r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?send\s+(?:an?\s+)?(?:sms|text)(?:\s+message)?\s+(?:to\s+)?([a-zA-Z0-9+\s]+)$"
            ]
            for pat in sms_patterns:
                sms_match = re.search(pat, normalized_sms)
                if sms_match:
                    groups = sms_match.groups()
                    if len(groups) == 1:
                        if "saying" in pat or "that" in pat:
                            contact = ""
                            msg_body = groups[0].strip()
                        else:
                            contact = groups[0].strip()
                            msg_body = ""
                    else:
                        contact = groups[0].strip()
                        msg_body = groups[1].strip() if groups[1] else ""

                    if contact in ("saying", "that", "message", "a message", "the message", "an sms", "a text"):
                        msg_body = f"{contact} {msg_body}".strip()
                        contact = ""

                    orig_contact = ""
                    if contact and not contact.startswith(("a ", "an ", "the ", "book ", "me ")):
                        c_idx = raw.lower().find(contact)
                        orig_contact = raw[c_idx:c_idx + len(contact)].strip().rstrip(".?!") if c_idx != -1 else contact.capitalize()
                        if not orig_contact:
                            orig_contact = contact.capitalize()

                    orig_body = ""
                    if msg_body:
                        body_idx = raw.lower().find(msg_body)
                        if body_idx != -1:
                            orig_body = raw[body_idx:body_idx + len(msg_body)].strip().rstrip(".?!")
                        else:
                            orig_body = msg_body

                    action_id = str(uuid.uuid4())
                    title = f"Text {orig_contact}" if orig_contact else "SMS (Specify Recipient)"
                    summary = f"Send SMS to '{orig_contact}': \"{orig_body or 'Open composer'}\"" if orig_contact else f"Send SMS: \"{orig_body}\" (Recipient needed)"
                    return ActionProposalPayload(
                        action_id=action_id,
                        action_type="send_sms",
                        title=title,
                        summary=summary,
                        requires_confirmation=True,
                        payload={
                            "contact": orig_contact,
                            "phone_number": orig_contact if re.match(r"^\+?[\d\s\-()]+$", orig_contact) else "",
                            "message": orig_body
                        },
                        account_or_target="Android SMS Telephony (SENDTO)",
                        side_effects=["Resolves contact phone number and launches SMS messenger with pre-filled text (Tap Send to deliver)"]
                    )

        # -------------------------------------------------------------
        # 4. LOOKUP CONTACT (lookup_contact)
        # -------------------------------------------------------------
        contact_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:find|search|lookup|look\s+up)\s+(?:the\s+)?contact(?:\s+for)?\s+([^?]+)$",
            msg_lower
        ) or re.search(
            r"^(?:what\s+is\s+|get\s+)?(?:the\s+)?phone\s+number\s+of\s+([^?]+)$",
            msg_lower
        )
        if contact_match:
            target = contact_match.group(1).strip().rstrip(".?!")
            action_id = str(uuid.uuid4())
            return ActionProposalPayload(
                action_id=action_id,
                action_type="lookup_contact",
                title=f"Find Contact: {target}",
                summary=f"Search device address book for \"{target}\"",
                requires_confirmation=True,
                payload={
                    "query": target,
                    "name": target
                },
                account_or_target="Device Address Book (ContactsContract)",
                side_effects=["Queries device contacts with candidate disambiguation"]
            )

        # -------------------------------------------------------------
        # 5. CREATE REMINDER (create_reminder)
        # -------------------------------------------------------------
        reminder_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?remind\s+me\s+(.+)$",
            msg_lower
        ) or re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:create|set|add)\s+(?:a\s+|an\s+)?reminder(?:\s+(?:to|for|about)\s+.+)?$",
            msg_lower
        )
        if reminder_match and "what" not in msg_lower:
            hour, minute, due_at_millis = self._parse_time_components(raw)
            
            # Extract clean title by removing time phrases without destroying descriptive numbers
            cleaned = re.sub(r"(?i)^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:remind\s+me\s+|create\s+(?:a\s+)?reminder\s+(?:to\s+|for\s+)?|set\s+(?:a\s+)?reminder\s+(?:to\s+|for\s+)?)", "", raw.strip())
            cleaned = re.sub(r"(?i)\bin\s+\d+\s*(?:mins?|minutes?|secs?|seconds?|hours?|hrs?)\b", "", cleaned)
            cleaned = re.sub(r"(?i)\btomorrow\b", "", cleaned)
            cleaned = re.sub(r"(?i)\bat\s+\d{1,2}(?::\d{2})?\s*(?:am|pm)?\b", "", cleaned)
            cleaned = re.sub(r"(?i)\bfor\s+\d{1,2}(?::\d{2})?\s*(?:am|pm)?\b", "", cleaned)
            cleaned = re.sub(r"(?i)^to\s+", "", cleaned.strip())
            
            title = cleaned.strip()
            if not title:
                title = "Reminder"
            title = title.rstrip(".?!")
            title = title[0].upper() + title[1:] if len(title) > 1 else title.upper()

            dt = datetime.fromtimestamp(due_at_millis / 1000.0)
            time_display = dt.strftime("%b %d at %I:%M %p")

            action_id = str(uuid.uuid4())
            return ActionProposalPayload(
                action_id=action_id,
                action_type="create_reminder",
                title=f"Reminder: {title}",
                summary=f"Schedule reminder \"{title}\" for {time_display}",
                requires_confirmation=True,
                payload={
                    "title": title,
                    "due_at": str(due_at_millis),
                    "timezone": "UTC",
                    "repeat_rule": None
                },
                account_or_target="Local Device Notifications & Room Database",
                side_effects=["Schedules exact alarm with heads-up notification"]
            )

        # -------------------------------------------------------------
        # 6. CREATE CALENDAR EVENT (create_event)
        # -------------------------------------------------------------
        calendar_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:schedule|create|add)\s+(?:a\s+|an\s+)?(?:meeting|appointment|event|calendar\s+event)(?:\s+(?:called|for|at|on|tomorrow|with).*)?$",
            msg_lower
        ) or re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?add\s+(.+)\s+to\s+(?:my\s+)?calendar(?:\s+(?:at|for|on|tomorrow).*)?$",
            msg_lower
        )
        if calendar_match and "what" not in msg_lower and "how" not in msg_lower:
            hour, minute, start_millis = self._parse_time_components(raw)
            end_millis = start_millis + 3600 * 1000
            
            cleaned_title = raw.strip()
            for prefix in [
                "schedule a meeting called", "schedule a meeting", "schedule an appointment for",
                "schedule an appointment called", "schedule event", "create event", "create a meeting called",
                "create a meeting", "add to calendar", "create a", "schedule a", "schedule"
            ]:
                if msg_lower.startswith(prefix):
                    cleaned_title = raw[len(prefix):].strip()
                    break
            
            cleaned_title = re.sub(r"(?i)\s+(?:tomorrow|at\s+\d+|from\s+\d+|for\s+\d+).*$", "", cleaned_title)
            title = cleaned_title.strip().rstrip(".?!")
            if not title:
                title = "Meeting"
            title = title[0].upper() + title[1:] if len(title) > 1 else title.upper()

            dt_start = datetime.fromtimestamp(start_millis / 1000.0)
            time_display = dt_start.strftime("%b %d at %I:%M %p")

            action_id = str(uuid.uuid4())
            return ActionProposalPayload(
                action_id=action_id,
                action_type="create_event",
                title=f"Calendar: {title}",
                summary=f"Create calendar event \"{title}\" starting {time_display}",
                requires_confirmation=True,
                payload={
                    "title": title,
                    "start_at": str(start_millis),
                    "end_at": str(end_millis),
                    "location": "Default Location",
                    "description": "Scheduled via FRIDAY AI Assistant"
                },
                account_or_target="Primary Android Calendar Account (Google Calendar)",
                side_effects=["Inserts verified event into device Calendar provider with conflict check"]
            )

        # -------------------------------------------------------------
        # 7. SAVE MEMORY (save_memory)
        # -------------------------------------------------------------
        memory_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:remember|save\s+memory|store\s+memory|keep\s+in\s+mind)(?:\s+(?:that|this)?:?\s*)(.+)$",
            msg_lower
        ) or re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?take\s+a\s+note\s+(?:that\s+)?(.+)$",
            msg_lower
        ) or re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?add\s+(?:to\s+)?memory(?:\s+(?:that|this)?:?\s*)(.+)$",
            msg_lower
        )
        if memory_match and "what" not in msg_lower and "how" not in msg_lower and "why" not in msg_lower:
            cleaned_val = raw.strip()
            for prefix in [
                "please remember that ", "please remember this: ", "please remember: ", "please remember ",
                "remember that ", "remember this: ", "remember: ", "remember ",
                "keep in mind that ", "keep in mind ",
                "save memory that ", "save memory ",
                "take a note that ", "take a note ",
                "add to memory that ", "add to memory "
            ]:
                if msg_lower.startswith(prefix):
                    cleaned_val = raw[len(prefix):].strip()
                    break

            cleaned_val = cleaned_val.strip().rstrip(".?!")
            if cleaned_val:
                action_id = str(uuid.uuid4())
                return ActionProposalPayload(
                    action_id=action_id,
                    action_type="save_memory",
                    title=f"Save Memory: {cleaned_val[:35]}",
                    summary=f"Store memory in long-term memory bank: \"{cleaned_val}\"",
                    requires_confirmation=True,
                    payload={
                        "value": cleaned_val,
                        "type": "PREFERENCE",
                        "source": "USER_EXPLICIT"
                    },
                    account_or_target="Local Encrypted Memory Bank (Room DB)",
                    side_effects=["Persists preference for cross-session conversational recall"]
                )

        # -------------------------------------------------------------
        # 8. FORGET / DELETE MEMORY (delete_memory)
        # -------------------------------------------------------------
        forget_match = re.search(
            r"^(?:can\s+you\s+|could\s+you\s+|please\s+)?(?:forget|delete\s+memory|remove\s+memory|clear\s+memory)(?:\s+(?:that|about)?:?\s*)(.+)$",
            msg_lower
        )
        if forget_match and "what" not in msg_lower:
            query_val = raw.strip()
            for prefix in [
                "please forget that ", "please forget about ", "please forget ",
                "forget that ", "forget about ", "forget ",
                "delete memory that ", "delete memory about ", "delete memory ",
                "remove memory that ", "remove memory ", "clear memory "
            ]:
                if msg_lower.startswith(prefix):
                    query_val = raw[len(prefix):].strip()
                    break

            query_val = query_val.strip().rstrip(".?!")
            if query_val:
                action_id = str(uuid.uuid4())
                return ActionProposalPayload(
                    action_id=action_id,
                    action_type="delete_memory",
                    title=f"Forget Memory: {query_val[:35]}",
                    summary=f"Remove matching item from long-term memory store",
                    requires_confirmation=True,
                    payload={
                        "query": query_val
                    },
                    account_or_target="Local Encrypted Memory Bank (Room DB)",
                    side_effects=["Permanently removes matching item from long-term memory"]
                )

        return None

    def _stream_nvidia_llm_sync(self, messages: List[Dict[str, str]]):
        api_key = settings.NVIDIA_API_KEY
        if not api_key or api_key.startswith("mock_"):
            return

        ctx = ssl.create_default_context()
        payload = {
            "model": self.MODEL_NAME,
            "messages": messages,
            "max_tokens": 512,
            "temperature": 0.7,
            "stream": True,
            "stream_options": {"include_usage": True}
        }
        
        req = urllib.request.Request(
            self.NVIDIA_API_URL,
            data=json.dumps(payload).encode("utf-8"),
            headers={
                "Content-Type": "application/json",
                "Authorization": f"Bearer {api_key}"
            }
        )
        
        with urllib.request.urlopen(req, context=ctx, timeout=20) as resp:
            for line in resp:
                line_str = line.decode("utf-8").strip()
                if line_str.startswith("data: ") and line_str != "data: [DONE]":
                    try:
                        data = json.loads(line_str[6:])
                        choices = data.get("choices", [])
                        if choices:
                            delta = choices[0].get("delta", {}).get("content", "")
                            if delta:
                                yield ("token", delta)
                        if "usage" in data and data["usage"]:
                            yield ("usage", data["usage"])
                    except Exception:
                        pass

    async def stream_chat_response(
        self,
        message: str,
        history: Optional[List[Dict[str, str]]] = None,
        locale: str = "en-US",
        timezone: str = "UTC",
        memories: Optional[List[str]] = None
    ) -> AsyncGenerator[str, None]:
        # 1. Deterministic Action Intent Check
        proposal = self.detect_action_intent(message)
        if proposal is not None:
            prefix_map = {
                "set_alarm": "I've prepared an **alarm** for you:",
                "make_call": "I've prepared a **phone call**:",
                "open_app": f"Opening **{proposal.payload.get('app_name', 'app')}**...",
                "lookup_contact": f"Looking up **{proposal.payload.get('query', 'contact')}** in contacts:",
                "create_reminder": "I've prepared a **reminder** for you:",
                "create_event": "I've prepared a **calendar event** for you:",
                "save_memory": "I've prepared to **save this memory**:",
                "delete_memory": "I've prepared to **forget this memory**:",
                "send_whatsapp": (
                    f"I've prepared a **WhatsApp message** for **{proposal.payload.get('contact')}**:"
                    if proposal.payload.get("contact")
                    else "I've prepared a **WhatsApp message** (please specify the recipient):"
                ),
                "send_sms": (
                    f"I've prepared an **SMS** for **{proposal.payload.get('contact')}**:"
                    if proposal.payload.get("contact")
                    else "I've prepared an **SMS** (please specify the recipient):"
                )
            }
            text_prefix = prefix_map.get(proposal.action_type, "Action prepared:")
            for token in text_prefix.split(" "):
                yield f"event: token\ndata: {json.dumps({'delta': token + ' '})}\n\n"
                await asyncio.sleep(0.01)

            yield f"event: action_proposal\ndata: {json.dumps(proposal.model_dump())}\n\n"
            yield f"event: done\ndata: {json.dumps({'status': 'action_proposed', 'action_id': proposal.action_id})}\n\n"
            return

        # 2. Conversational LLM Stream
        system_prompt = (
            "You are FRIDAY, a sophisticated, concise, and helpful personal AI assistant. "
            "Respond naturally, intelligently, and clearly using clean Markdown formatting when helpful. "
            "Keep answers concise and direct so they sound great when read aloud via speech synthesis."
        )

        if memories:
            memory_block = "\n".join(f"- {m}" for m in memories if m.strip())
            if memory_block:
                system_prompt += f"\n\nUser Long-Term Memory / Preferences:\n{memory_block}"

        messages = [{"role": "system", "content": system_prompt}]
        bounded_history = self._prepare_bounded_context(history)
        messages.extend(bounded_history)
        messages.append({"role": "user", "content": message})

        prompt_chars = sum(len(m.get("content", "")) for m in messages)
        prompt_tokens_est = max(1, prompt_chars // 4)
        token_count = 0
        reported_usage = None
        loop = asyncio.get_event_loop()

        try:
            queue = asyncio.Queue()

            def run_generator():
                try:
                    for item in self._stream_nvidia_llm_sync(messages):
                        loop.call_soon_threadsafe(queue.put_nowait, item)
                except Exception:
                    pass
                finally:
                    loop.call_soon_threadsafe(queue.put_nowait, None)

            loop.run_in_executor(None, run_generator)

            while True:
                item = await queue.get()
                if item is None:
                    break
                kind, val = item
                if kind == "token":
                    token_count += 1
                    yield f"event: token\ndata: {json.dumps({'delta': val})}\n\n"
                    await asyncio.sleep(0.005)
                elif kind == "usage":
                    reported_usage = val

        except Exception:
            pass

        if token_count == 0:
            msg_clean = message.strip().lower()
            if any(w in msg_clean for w in ["joke", "funny", "laugh"]):
                fallback_text = "Why don't scientists trust atoms? Because they make up everything!"
            elif any(w in msg_clean for w in ["who are you", "what is your name"]):
                fallback_text = "I am **FRIDAY**, your personal AI assistant."
            elif any(w in msg_clean for w in ["what can you do", "help", "features", "capabilities"]):
                fallback_text = "I can set alarms, create reminders, manage calendar events, look up contacts, make phone calls, launch apps, and answer any questions you have."
            elif msg_clean in ["hi", "hello", "hey", "good morning", "good evening", "good afternoon"]:
                fallback_text = "Hello! How can I help you today?"
            elif "artificial intelligence" in msg_clean or "what is ai" in msg_clean:
                fallback_text = "**Artificial intelligence (AI)** is the simulation of human intelligence processes by computer systems, including learning, reasoning, problem-solving, and natural language understanding."
            else:
                fallback_text = f"I am analyzing your request: \"{message.strip()}\". How can I assist you further?"
            for token in fallback_text.split(" "):
                token_count += 1
                yield f"event: token\ndata: {json.dumps({'delta': token + ' '})}\n\n"
                await asyncio.sleep(0.01)

        # Emit authoritatively reported usage or locally tracked token metrics
        final_prompt_tokens = reported_usage.get("prompt_tokens", prompt_tokens_est) if reported_usage else prompt_tokens_est
        final_completion_tokens = reported_usage.get("completion_tokens", token_count) if reported_usage else token_count
        final_total_tokens = reported_usage.get("total_tokens", final_prompt_tokens + final_completion_tokens) if reported_usage else (final_prompt_tokens + final_completion_tokens)

        usage_payload = {
            "prompt_tokens": final_prompt_tokens,
            "completion_tokens": final_completion_tokens,
            "total_tokens": final_total_tokens,
            "model": self.MODEL_NAME,
            "authoritative": bool(reported_usage)
        }
        yield f"event: usage\ndata: {json.dumps(usage_payload)}\n\n"
        yield f"event: done\ndata: {json.dumps({'status': 'completed'})}\n\n"

llm_orchestrator = LLMOrchestrator()

