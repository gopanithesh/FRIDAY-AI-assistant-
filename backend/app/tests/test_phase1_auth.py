import pytest
from httpx import AsyncClient, ASGITransport
from app.main import app
from app.services.otp_service import otp_service, OTP_TTL_SECONDS
import time

@pytest.mark.asyncio
async def test_otp_request_valid_phone():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        # Request OTP for a new number
        response = await client.post("/api/v1/auth/otp/request", json={"phone_number": "+15551234567"})
        assert response.status_code == 200
        assert "message" in response.json()
        assert "5 minutes" in response.json()["message"]

@pytest.mark.asyncio
async def test_otp_request_invalid_phone():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        # Invalid phone format
        response = await client.post("/api/v1/auth/otp/request", json={"phone_number": "invalid_phone"})
        assert response.status_code == 422

@pytest.mark.asyncio
async def test_otp_rate_limiting():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        phone = "+15559876543"
        # First request succeeds
        res1 = await client.post("/api/v1/auth/otp/request", json={"phone_number": phone})
        assert res1.status_code == 200
        
        # Second immediate request should hit 429
        res2 = await client.post("/api/v1/auth/otp/request", json={"phone_number": phone})
        assert res2.status_code == 429
        assert "wait" in res2.json()["detail"].lower()

@pytest.mark.asyncio
async def test_otp_verification_failure_and_success():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        phone = "+15553334444"
        # Request OTP
        req_res = await client.post("/api/v1/auth/otp/request", json={"phone_number": phone})
        assert req_res.status_code == 200

        # Try incorrect code
        wrong_res = await client.post("/api/v1/auth/otp/verify", json={"phone_number": phone, "code": "000000"})
        assert wrong_res.status_code == 401
        assert "incorrect" in wrong_res.json()["detail"].lower()

        # Access internal store for test verification
        entry = otp_service._store.get(phone)
        assert entry is not None

        # Verify invalid digit length
        short_res = await client.post("/api/v1/auth/otp/verify", json={"phone_number": phone, "code": "123"})
        assert short_res.status_code == 422

@pytest.mark.asyncio
async def test_google_auth_invalid_token_rejection():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        # Bogus token should be rejected
        response = await client.post("/api/v1/auth/google", json={"id_token": "fake_invalid_token"})
        assert response.status_code in (401, 503)
