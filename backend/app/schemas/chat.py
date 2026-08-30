from pydantic import BaseModel
from typing import Optional, Dict, Any, List
from datetime import datetime

class ChatRequest(BaseModel):
    conversation_id: Optional[str] = None
    message: str
    locale: str = "en-US"
    timezone: str = "UTC"
    memories: Optional[List[str]] = None

class ActionProposalPayload(BaseModel):
    action_id: str
    action_type: str
    title: str
    summary: str
    requires_confirmation: bool = True
    payload: Dict[str, Any]
    account_or_target: str
    side_effects: List[str]

class MessageResponse(BaseModel):
    id: str
    conversation_id: str
    role: str
    content: str
    status: str
    action_proposal: Optional[ActionProposalPayload] = None
    created_at: datetime

    class Config:
        from_attributes = True

class ConversationResponse(BaseModel):
    id: str
    title: str
    created_at: datetime
    updated_at: datetime

    class Config:
        from_attributes = True

class ConversationCreateRequest(BaseModel):
    title: Optional[str] = "New Conversation"

class ConversationTitleUpdateRequest(BaseModel):
    title: str
