from fastapi import APIRouter
from app.api.v1.endpoints import auth, chat, tasks, memories, actions

api_router = APIRouter()

api_router.include_router(auth.router, prefix="/auth", tags=["auth"])
api_router.include_router(chat.router, prefix="/chat", tags=["chat"])
api_router.include_router(tasks.router, prefix="/tasks", tags=["tasks"])
api_router.include_router(memories.router, prefix="/memories", tags=["memories"])
api_router.include_router(actions.router, prefix="/actions", tags=["actions"])
