import uuid
import pytest
from httpx import AsyncClient, ASGITransport
from app.main import app
from app.core.security import create_access_token
from app.core.database import AsyncSessionLocal
from app.models.user import User

@pytest.mark.asyncio
async def test_idempotency_user_isolation():
    u_suffix = str(uuid.uuid4())[:8]
    # Create two test users
    async with AsyncSessionLocal() as session:
        user1 = User(email=f"u1_{u_suffix}@audit.com", hashed_password="pw1")
        user2 = User(email=f"u2_{u_suffix}@audit.com", hashed_password="pw2")
        session.add_all([user1, user2])
        await session.commit()
        await session.refresh(user1)
        await session.refresh(user2)
        u1_id, u2_id = user1.id, user2.id
    token1 = create_access_token(subject=u1_id)
    token2 = create_access_token(subject=u2_id)
    idempotency_key = f"key_{uuid.uuid4()}"

    a1_id = f"act_{uuid.uuid4()}"
    a2_id = f"act_{uuid.uuid4()}"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        # User 1 confirms an action with a specific idempotency key
        res1 = await client.post(
            f"/api/v1/actions/{a1_id}/confirm",
            headers={"Authorization": f"Bearer {token1}"},
            json={"idempotency_key": idempotency_key, "edits": {"note": "u1"}}
        )
        assert res1.status_code == 200
        assert res1.json()["id"] == a1_id

        # User 2 attempts to confirm with the same idempotency key
        # User 2 must NOT receive User 1's action audit
        res2 = await client.post(
            f"/api/v1/actions/{a2_id}/confirm",
            headers={"Authorization": f"Bearer {token2}"},
            json={"idempotency_key": idempotency_key, "edits": {"note": "u2"}}
        )
        assert res2.status_code == 200
        assert res2.json()["id"] == a2_id
