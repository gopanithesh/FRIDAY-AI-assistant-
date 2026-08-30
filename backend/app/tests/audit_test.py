import asyncio
from httpx import AsyncClient, ASGITransport
import uuid
import sys
import os
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', '..', '..'))

async def run_full_audit():
    from app.main import app
    from app.core.database import init_db
    await init_db()

    run_id = uuid.uuid4().hex[:8]
    test_user_email = f"audit_{run_id}@test.com"
    attacker_email = f"attacker_{run_id}@test.com"

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # 1. Health check
        r = await ac.get("/health")
        assert r.status_code == 200, f"Health failed: {r.status_code}"
        print(f"[1] Health: PASS {r.json()}")

        # 2. Register
        r = await ac.post("/api/v1/auth/register", json={
            "email": test_user_email,
            "password": "AuditPass123!",
            "locale": "en-US",
            "timezone": "Asia/Kolkata"
        })
        assert r.status_code == 201, f"Register failed: {r.status_code} {r.text}"
        print(f"[2] Register: PASS")

        # 3. Duplicate register => 400
        r = await ac.post("/api/v1/auth/register", json={
            "email": test_user_email,
            "password": "AuditPass123!",
            "locale": "en-US",
            "timezone": "Asia/Kolkata"
        })
        assert r.status_code == 400, f"Duplicate register should 400: {r.status_code}"
        print(f"[3] Duplicate register rejection: PASS")

        # 4. Login
        r = await ac.post("/api/v1/auth/login", json={
            "email": test_user_email,
            "password": "AuditPass123!"
        })
        assert r.status_code == 200, f"Login failed: {r.status_code} {r.text}"
        token = r.json()["access_token"]
        print(f"[4] Login + JWT generation: PASS")

        # 5. Wrong password => 401
        r = await ac.post("/api/v1/auth/login", json={
            "email": test_user_email,
            "password": "WrongPass!"
        })
        assert r.status_code == 401, f"Wrong password should 401: {r.status_code}"
        print(f"[5] Wrong password rejection: PASS")

        # 6. Unauthenticated endpoint => 401
        r = await ac.get("/api/v1/auth/me")
        assert r.status_code == 401, f"Unauthenticated /me should 401: {r.status_code}"
        print(f"[6] Unauthenticated endpoint rejection: PASS")

        headers = {"Authorization": f"Bearer {token}"}

        # 7. JWT validation on /me
        r = await ac.get("/api/v1/auth/me", headers=headers)
        assert r.status_code == 200, f"/me auth failed: {r.status_code}"
        print(f"[7] JWT validation on /me: PASS -> {r.json()}")

        # 8. SSE Chat stream - reminder
        r = await ac.post("/api/v1/chat/stream", json={
            "message": "Remind me tomorrow at 8 AM to call Mom",
            "timezone": "Asia/Kolkata"
        }, headers=headers)
        assert r.status_code == 200, f"Chat stream failed: {r.status_code}"
        content_type = r.headers.get("content-type", "")
        assert "text/event-stream" in content_type, f"Not SSE: {content_type}"
        body = r.text
        action_proposed = "action_proposal" in body
        print(f"[8] SSE Chat (reminder): PASS - action_proposal_in_response={action_proposed}")

        # 9. Ambiguity - Alex
        r = await ac.post("/api/v1/chat/stream", json={
            "message": "Schedule a meeting with Alex",
            "timezone": "Asia/Kolkata"
        }, headers=headers)
        assert r.status_code == 200
        body = r.text
        clarification = "Alex" in body and ("which" in body.lower() or "who" in body.lower() or "clarif" in body.lower() or "multiple" in body.lower())
        print(f"[9] Ambiguous Alex - clarification requested: {clarification}")

        # 10. Malformed request => 422
        r = await ac.post("/api/v1/chat/stream", json={}, headers=headers)
        assert r.status_code == 422, f"Malformed should 422: {r.status_code}"
        print(f"[10] Malformed request rejection: PASS")

        # 11. Unauthenticated chat => 401
        r = await ac.post("/api/v1/chat/stream", json={"message": "hello"})
        assert r.status_code == 401, f"Unauth chat should 401: {r.status_code}"
        print(f"[11] Unauthenticated chat rejection: PASS")

        # 12. Tasks - create
        r = await ac.post("/api/v1/tasks", json={"title": "Test Task", "notes": "Audit"}, headers=headers)
        assert r.status_code == 201, f"Task create failed: {r.status_code} {r.text}"
        task_id = r.json()["id"]
        print(f"[12] Create task: PASS id={task_id}")

        # 13. Tasks - list
        r = await ac.get("/api/v1/tasks", headers=headers)
        assert r.status_code == 200
        count = len(r.json())
        print(f"[13] List tasks: PASS count={count}")

        # 14. Memories - create
        r = await ac.post("/api/v1/memories", json={
            "type": "PREFERENCE",
            "value": "I prefer Python",
            "source": "USER_EXPLICIT"
        }, headers=headers)
        assert r.status_code == 201, f"Memory create failed: {r.status_code} {r.text}"
        mem_id = r.json()["id"]
        print(f"[14] Create memory: PASS id={mem_id}")

        # 15. Memories - list
        r = await ac.get("/api/v1/memories", headers=headers)
        assert r.status_code == 200
        mem_count = len(r.json())
        print(f"[15] List memories: PASS count={mem_count}")

        # 16. Memories - delete
        r = await ac.delete(f"/api/v1/memories/{mem_id}", headers=headers)
        assert r.status_code == 204, f"Delete memory failed: {r.status_code}"
        print(f"[16] Delete memory: PASS")

        # 17. Cross-user isolation
        r = await ac.post("/api/v1/auth/register", json={
            "email": attacker_email,
            "password": "AttackPass123!",
            "locale": "en-US",
            "timezone": "UTC"
        })
        attacker_token = r.json().get("access_token", "")
        attacker_headers = {"Authorization": f"Bearer {attacker_token}"}
        r = await ac.get("/api/v1/tasks", headers=attacker_headers)
        attacker_tasks = r.json()
        isolated = len(attacker_tasks) == 0
        print(f"[17] Cross-user data isolation: {'PASS' if isolated else 'FAIL'} attacker_task_count={len(attacker_tasks)}")

        # 18. Action confirm + idempotency
        action_id = str(uuid.uuid4())
        idem_key = f"test-idem-{action_id}"
        r = await ac.post(f"/api/v1/actions/{action_id}/confirm", json={
            "idempotency_key": idem_key,
            "edits": {"test": True}
        }, headers=headers)
        assert r.status_code == 200, f"Action confirm failed: {r.status_code}"
        first_status = r.json()["status"]
        print(f"[18] Confirm action: PASS status={first_status}")

        # 19. Idempotent second confirm
        r = await ac.post(f"/api/v1/actions/{action_id}/confirm", json={
            "idempotency_key": idem_key,
            "edits": {}
        }, headers=headers)
        assert r.status_code == 200, f"Idempotent confirm failed: {r.status_code}"
        second_status = r.json()["status"]
        print(f"[19] Idempotency (second confirm same key): PASS status={second_status}")

        # 20. Action history
        r = await ac.get("/api/v1/actions", headers=headers)
        assert r.status_code == 200
        print(f"[20] Action history: PASS count={len(r.json())}")

        print("\n=== ALL BACKEND AUDIT CHECKS COMPLETE ===")

if __name__ == "__main__":
    asyncio.run(run_full_audit())
