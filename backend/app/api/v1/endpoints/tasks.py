from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from typing import List
from datetime import datetime, timezone

from app.core.database import get_db
from app.api.v1.endpoints.auth import get_current_user
from app.models.user import User
from app.models.task import Task
from app.schemas.task import TaskCreate, TaskUpdate, TaskResponse, TaskSyncRequest, TaskSyncResponse

router = APIRouter()

@router.get("", response_model=List[TaskResponse])
async def list_tasks(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    result = await db.execute(
        select(Task).where(Task.user_id == current_user.id).order_by(Task.created_at.desc())
    )
    return result.scalars().all()

@router.post("", response_model=TaskResponse, status_code=status.HTTP_201_CREATED)
async def create_task(
    task_in: TaskCreate,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    task = Task(
        user_id=current_user.id,
        title=task_in.title,
        notes=task_in.notes,
        due_at=task_in.due_at,
        repeat_rule=task_in.repeat_rule,
        status="PENDING",
        is_synced=True
    )
    db.add(task)
    await db.commit()
    await db.refresh(task)
    return task

@router.post("/sync", response_model=TaskSyncResponse)
async def sync_tasks(
    sync_req: TaskSyncRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    for client_task in sync_req.client_tasks:
        task = Task(
            user_id=current_user.id,
            title=client_task.title,
            notes=client_task.notes,
            due_at=client_task.due_at,
            repeat_rule=client_task.repeat_rule,
            status="PENDING",
            is_synced=True
        )
        db.add(task)
    
    await db.commit()

    all_tasks_res = await db.execute(
        select(Task).where(Task.user_id == current_user.id)
    )
    all_tasks = all_tasks_res.scalars().all()
    return TaskSyncResponse(synced_tasks=all_tasks, sync_time=datetime.now(timezone.utc))
