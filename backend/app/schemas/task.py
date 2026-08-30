from pydantic import BaseModel
from typing import Optional, List
from datetime import datetime

class TaskCreate(BaseModel):
    title: str
    notes: Optional[str] = None
    due_at: Optional[datetime] = None
    repeat_rule: Optional[str] = None

class TaskUpdate(BaseModel):
    title: Optional[str] = None
    notes: Optional[str] = None
    due_at: Optional[datetime] = None
    repeat_rule: Optional[str] = None
    status: Optional[str] = None

class TaskResponse(BaseModel):
    id: str
    title: str
    notes: Optional[str] = None
    due_at: Optional[datetime] = None
    repeat_rule: Optional[str] = None
    status: str
    is_synced: bool
    created_at: datetime
    updated_at: datetime

    class Config:
        from_attributes = True

class TaskSyncRequest(BaseModel):
    client_tasks: List[TaskCreate]
    last_sync_time: Optional[datetime] = None

class TaskSyncResponse(BaseModel):
    synced_tasks: List[TaskResponse]
    sync_time: datetime
