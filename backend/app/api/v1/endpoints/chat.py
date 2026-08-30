import json
from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.responses import StreamingResponse
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from typing import List
import uuid

from app.core.database import get_db, AsyncSessionLocal
from app.api.v1.endpoints.auth import get_current_user
from app.models.user import User
from app.models.conversation import Conversation, Message
from app.schemas.chat import (
    ChatRequest,
    ConversationResponse,
    ConversationCreateRequest,
    ConversationTitleUpdateRequest,
    MessageResponse
)
from app.services.llm_orchestrator import llm_orchestrator

router = APIRouter()

@router.post("/stream")
async def chat_stream(
    chat_req: ChatRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    # Retrieve or create conversation session with strict authorization check
    conv_id = chat_req.conversation_id
    if not conv_id:
        title = chat_req.message[:40] if len(chat_req.message) <= 40 else chat_req.message[:37] + "..."
        conv = Conversation(user_id=current_user.id, title=title)
        db.add(conv)
        await db.commit()
        await db.refresh(conv)
        conv_id = conv.id
    else:
        result = await db.execute(
            select(Conversation).where(Conversation.id == conv_id)
        )
        conv = result.scalars().first()
        if conv:
            if conv.user_id != current_user.id:
                raise HTTPException(
                    status_code=status.HTTP_404_NOT_FOUND,
                    detail="Conversation not found"
                )
        else:
            title = chat_req.message[:40] if len(chat_req.message) <= 40 else chat_req.message[:37] + "..."
            conv = Conversation(id=conv_id, user_id=current_user.id, title=title)
            db.add(conv)
            await db.commit()
            await db.refresh(conv)

    # Fetch recent history for multi-turn conversational context
    history_result = await db.execute(
        select(Message)
        .where(Message.conversation_id == conv_id)
        .order_by(Message.created_at.desc())
        .limit(10)
    )
    recent_messages = history_result.scalars().all()
    history_dicts = [{"role": m.role, "content": m.content} for m in reversed(recent_messages)]

    # Persist user message
    user_msg = Message(
        conversation_id=conv_id,
        role="user",
        content=chat_req.message,
        status="SENT"
    )
    db.add(user_msg)
    await db.commit()

    async def stream_and_persist():
        accumulated_tokens = []
        action_proposal_id = None
        try:
            async for event_chunk in llm_orchestrator.stream_chat_response(
                message=chat_req.message,
                history=history_dicts,
                locale=chat_req.locale,
                timezone=chat_req.timezone,
                memories=chat_req.memories
            ):
                yield event_chunk
                if "event: token\n" in event_chunk:
                    try:
                        data_line = [line for line in event_chunk.split("\n") if line.startswith("data: ")][0]
                        parsed = json.loads(data_line[6:])
                        delta = parsed.get("delta", "")
                        accumulated_tokens.append(delta)
                    except Exception:
                        pass
                elif "event: action_proposal\n" in event_chunk:
                    try:
                        data_line = [line for line in event_chunk.split("\n") if line.startswith("data: ")][0]
                        parsed = json.loads(data_line[6:])
                        action_proposal_id = parsed.get("action_id")
                    except Exception:
                        pass
        finally:
            full_content = "".join(accumulated_tokens).strip()
            if full_content or action_proposal_id:
                try:
                    async with AsyncSessionLocal() as session:
                        asst_msg = Message(
                            conversation_id=conv_id,
                            role="assistant",
                            content=full_content if full_content else "Action proposal created.",
                            status="COMPLETED",
                            action_proposal_id=action_proposal_id
                        )
                        session.add(asst_msg)
                        await session.commit()
                except Exception:
                    pass

    return StreamingResponse(
        stream_and_persist(),
        media_type="text/event-stream"
    )

@router.get("/conversations", response_model=List[ConversationResponse])
async def list_conversations(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    result = await db.execute(
        select(Conversation)
        .where(Conversation.user_id == current_user.id)
        .order_by(Conversation.updated_at.desc())
    )
    return result.scalars().all()

@router.post("/conversations", response_model=ConversationResponse, status_code=201)
async def create_conversation(
    req: ConversationCreateRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    conv = Conversation(user_id=current_user.id, title=req.title or "New Conversation")
    db.add(conv)
    await db.commit()
    await db.refresh(conv)
    return conv

@router.get("/conversations/{conversation_id}/messages", response_model=List[MessageResponse])
async def get_conversation_messages(
    conversation_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    result = await db.execute(
        select(Conversation)
        .where(Conversation.id == conversation_id, Conversation.user_id == current_user.id)
    )
    conv = result.scalars().first()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation not found")

    msg_result = await db.execute(
        select(Message)
        .where(Message.conversation_id == conversation_id)
        .order_by(Message.created_at.asc())
    )
    return msg_result.scalars().all()

@router.patch("/conversations/{conversation_id}/title", response_model=ConversationResponse)
async def update_conversation_title(
    conversation_id: str,
    req: ConversationTitleUpdateRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    result = await db.execute(
        select(Conversation)
        .where(Conversation.id == conversation_id, Conversation.user_id == current_user.id)
    )
    conv = result.scalars().first()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation not found")

    conv.title = req.title.strip()
    await db.commit()
    await db.refresh(conv)
    return conv

@router.delete("/conversations/{conversation_id}", status_code=204)
async def delete_conversation(
    conversation_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db)
):
    result = await db.execute(
        select(Conversation)
        .where(Conversation.id == conversation_id, Conversation.user_id == current_user.id)
    )
    conv = result.scalars().first()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation not found")

    await db.delete(conv)
    await db.commit()
    return None
