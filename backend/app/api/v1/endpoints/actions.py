from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from typing import List
from datetime import datetime, timezone

from app.core.database import get_db
from app.api.v1.endpoints.auth import get_current_user
from app.models.user import User
from app.models.action import ActionAudit
from app.schemas.action import ActionConfirmRequest, ActionAuditResponse

router = APIRouter()

@router.get("", response_model=List[ActionAuditResponse])
async def list_action_history(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    result = await db.execute(
        select(ActionAudit).where(ActionAudit.user_id == current_user.id).order_by(ActionAudit.created_at.desc())
    )
    return result.scalars().all()

@router.post("/{action_id}/confirm", response_model=ActionAuditResponse)
async def confirm_action(
    action_id: str,
    confirm_req: ActionConfirmRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    # Check for idempotency key replay strictly scoped to current user
    if confirm_req.idempotency_key:
        existing_res = await db.execute(
            select(ActionAudit).where(
                ActionAudit.idempotency_key == confirm_req.idempotency_key,
                ActionAudit.user_id == current_user.id
            )
        )
        existing = existing_res.scalars().first()
        if existing:
            return existing

    result = await db.execute(
        select(ActionAudit).where(ActionAudit.id == action_id, ActionAudit.user_id == current_user.id)
    )
    audit = result.scalars().first()
    if not audit:
        # Create audit record for client-proposed action
        audit = ActionAudit(
            id=action_id,
            user_id=current_user.id,
            action_type="client_confirmed_action",
            payload=confirm_req.edits or {},
            status="EXECUTED",
            idempotency_key=confirm_req.idempotency_key,
            result_summary="Action confirmed and executed successfully with idempotency key protection.",
            executed_at=datetime.now(timezone.utc)
        )
        db.add(audit)
    else:
        audit.status = "EXECUTED"
        audit.idempotency_key = confirm_req.idempotency_key
        audit.executed_at = datetime.now(timezone.utc)
        audit.result_summary = "Action confirmed and executed successfully."
    
    await db.commit()
    await db.refresh(audit)
    return audit
