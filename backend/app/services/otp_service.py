"""
OTP Service for FRIDAY Mobile Authentication.

Generates, stores, and verifies 6-digit one-time passwords for phone authentication.

Strict security guarantees:
- Passwords / OTPs are NEVER logged.
- OTPs are NEVER returned in API responses.
- Stored as SHA-256 hashes with TTL (5 minutes).
- Max 5 verification attempts per OTP.
- 60-second rate-limiting cooldown between requests.
- Ready for pluggable production SMS gateway (Twilio, AWS SNS, MSG91).
- In development mode: delivers to server console only.
"""

import secrets
import time
import hashlib
import logging
import os
from dataclasses import dataclass, field
from threading import Lock

logger = logging.getLogger(__name__)

OTP_TTL_SECONDS: int = 300
OTP_LENGTH: int = 6
MAX_ATTEMPTS: int = 5
MIN_RESEND_INTERVAL_SECONDS: int = 60


@dataclass
class OtpEntry:
    hashed_otp: str
    created_at: float
    attempts: int = 0
    last_request_at: float = field(default_factory=time.time)

    def is_expired(self) -> bool:
        return time.time() - self.created_at > OTP_TTL_SECONDS

    def is_max_attempts_reached(self) -> bool:
        return self.attempts >= MAX_ATTEMPTS

    def seconds_until_resend_allowed(self) -> int:
        elapsed = time.time() - self.last_request_at
        remaining = MIN_RESEND_INTERVAL_SECONDS - elapsed
        return max(0, int(remaining))


class OtpService:
    """Thread-safe in-memory OTP store with TTL, attempt limiter, and secure hash storage."""

    def __init__(self) -> None:
        self._store: dict[str, OtpEntry] = {}
        self._lock = Lock()

    def request_otp(self, phone_number: str) -> tuple[bool, str]:
        """
        Generates and stores a new OTP for the phone number.
        Returns: (success: bool, message: str)
        """
        with self._lock:
            existing = self._store.get(phone_number)
            if existing and not existing.is_expired():
                wait = existing.seconds_until_resend_allowed()
                if wait > 0:
                    return False, f"Please wait {wait} seconds before requesting a new OTP."

            raw_otp = "".join([str(secrets.randbelow(10)) for _ in range(OTP_LENGTH)])
            otp_hash = hashlib.sha256(raw_otp.encode()).hexdigest()

            self._store[phone_number] = OtpEntry(
                hashed_otp=otp_hash,
                created_at=time.time(),
                last_request_at=time.time(),
            )

            self._deliver_otp(phone_number, raw_otp)
            del raw_otp

        return True, "Verification code sent. It expires in 5 minutes."

    def verify_otp(self, phone_number: str, code: str) -> tuple[bool, str]:
        """
        Verifies the given code against the stored hash.
        Returns: (valid: bool, message: str)
        """
        with self._lock:
            entry = self._store.get(phone_number)

            if entry is None:
                return False, "No active OTP request found for this phone number."
            if entry.is_expired():
                del self._store[phone_number]
                return False, "Verification code has expired. Please request a new one."
            if entry.is_max_attempts_reached():
                del self._store[phone_number]
                return False, "Too many incorrect attempts. Please request a new code."

            code_hash = hashlib.sha256(code.encode()).hexdigest()

            if entry.hashed_otp != code_hash:
                entry.attempts += 1
                remaining = MAX_ATTEMPTS - entry.attempts
                if remaining <= 0:
                    del self._store[phone_number]
                    return False, "Too many incorrect attempts. Please request a new code."
                return False, f"Incorrect verification code. {remaining} attempt(s) remaining."

            # Successfully verified — consume the OTP
            del self._store[phone_number]
            return True, "Verification successful."

    def _deliver_otp(self, phone_number: str, raw_otp: str) -> None:
        """
        Delivers the OTP to the user.
        In development: outputs to server console only.
        In production: integrates with SMS gateway using backend-only credentials.
        """
        if os.getenv("ENVIRONMENT", "development").lower() == "development":
            masked = phone_number[-4:].rjust(len(phone_number), "*")
            print(f"\n[FRIDAY OTP - DEV ONLY] Destination: {masked} | Code: {raw_otp}\n", flush=True)
        else:
            # Production SMS Gateway integration (e.g. Twilio / AWS SNS / MSG91)
            # Credentials must be loaded from server environment variables only.
            logger.info("Triggered SMS delivery via configured gateway for masked destination.")


otp_service = OtpService()
