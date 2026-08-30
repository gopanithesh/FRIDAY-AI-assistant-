from pydantic import BaseModel
from typing import Optional
from datetime import datetime

class MemoryCreate(BaseModel):
    type: str # PREFERENCE, FACT, CONTEXT
    value: str
    source: str = "USER_EXPLICIT"

class MemoryResponse(BaseModel):
    id: str
    type: str
    value: str
    source: str
    is_paused: bool
    saved_at: datetime

    class Config:
        from_attributes = True
