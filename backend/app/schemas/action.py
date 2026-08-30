from pydantic import BaseModel
from typing import Optional, Dict, Any
from datetime import datetime

class ActionConfirmRequest(BaseModel):
    idempotency_key: str
    edits: Optional[Dict[str, Any]] = None

class ActionAuditResponse(BaseModel):
    id: str
    action_type: str
    payload: Dict[str, Any]
    status: str
    idempotency_key: Optional[str] = None
    result_summary: Optional[str] = None
    created_at: datetime
    executed_at: Optional[datetime] = None

    class Config:
        from_attributes = True
