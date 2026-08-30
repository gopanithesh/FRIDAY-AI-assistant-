from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.security import OAuth2PasswordBearer
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
import logging
import os

from app.core.database import get_db
from app.core.security import verify_password, get_password_hash, create_access_token, create_refresh_token, decode_token
from app.models.user import User
from app.schemas.auth import (
    UserRegister, UserLogin, OtpRequest, OtpVerify, GoogleAuthRequest,
    Token, TokenRefresh, UserResponse
)
from app.services.otp_service import otp_service

logger = logging.getLogger(__name__)
router = APIRouter()
oauth2_scheme = OAuth2PasswordBearer(tokenUrl="/api/v1/auth/login")


async def get_current_user(token: str = Depends(oauth2_scheme), db: AsyncSession = Depends(get_db)) -> User:
    payload = decode_token(token)
    user_id = payload.get("sub")
    if not user_id or payload.get("type") != "access":
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid or expired authentication token")

    result = await db.execute(select(User).where(User.id == user_id))
    user = result.scalars().first()
    if not user:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="User not found")
    return user


# ─── Mobile OTP Authentication ───────────────────────────────────────────────

@router.post("/otp/request", status_code=status.HTTP_200_OK)
async def request_otp(body: OtpRequest):
    """
    Request an OTP for mobile phone authentication.
    Applies cooldown and rate limits. The OTP code is never sent to the client.
    """
    success, message = otp_service.request_otp(body.phone_number)
    if not success:
        raise HTTPException(status_code=status.HTTP_429_TOO_MANY_REQUESTS, detail=message)
    return {"message": message}


@router.post("/otp/verify", response_model=Token)
async def verify_otp(body: OtpVerify, db: AsyncSession = Depends(get_db)):
    """
    Verify the 6-digit OTP code.
    On success, creates or returns the user and issues a JWT token pair.
    """
    valid, message = otp_service.verify_otp(body.phone_number, body.code)
    if not valid:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail=message)

    result = await db.execute(select(User).where(User.phone_number == body.phone_number))
    user = result.scalars().first()

    if not user:
        user = User(phone_number=body.phone_number)
        db.add(user)
        await db.commit()
        await db.refresh(user)
        logger.info("Created new user via Mobile OTP authentication")
    else:
        logger.info("Authenticated existing user via Mobile OTP")

    return Token(
        access_token=create_access_token(subject=user.id),
        refresh_token=create_refresh_token(subject=user.id),
    )


# ─── Google Authentication ───────────────────────────────────────────────────

@router.post("/google", response_model=Token)
async def google_auth(body: GoogleAuthRequest, db: AsyncSession = Depends(get_db)):
    """
    Verifies a Google ID token server-side.
    Creates or links the user account and returns a JWT token pair.
    """
    google_client_id = os.getenv("GOOGLE_CLIENT_ID", "")
    google_payload = await _verify_google_id_token(body.id_token, google_client_id)

    google_sub = google_payload.get("sub")
    email = google_payload.get("email")
    name = google_payload.get("name")

    if not google_sub:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid Google authentication credential")

    result = await db.execute(select(User).where(User.google_sub == google_sub))
    user = result.scalars().first()

    if not user and email:
        result = await db.execute(select(User).where(User.email == email))
        user = result.scalars().first()
        if user:
            user.google_sub = google_sub
            if name and not user.display_name:
                user.display_name = name
            await db.commit()

    if not user:
        user = User(google_sub=google_sub, email=email, display_name=name)
        db.add(user)
        await db.commit()
        await db.refresh(user)
        logger.info("Created new user via Google authentication")
    else:
        logger.info("Authenticated existing user via Google")

    return Token(
        access_token=create_access_token(subject=user.id),
        refresh_token=create_refresh_token(subject=user.id),
    )


async def _verify_google_id_token(id_token: str, client_id: str) -> dict:
    """Verifies the Google ID token via Google's tokeninfo endpoint."""
    import httpx
    try:
        async with httpx.AsyncClient(timeout=10.0) as client:
            response = await client.get(
                "https://oauth2.googleapis.com/tokeninfo",
                params={"id_token": id_token},
            )
        if response.status_code != 200:
            raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid Google token")

        payload = response.json()
        if client_id:
            aud = payload.get("aud", "")
            if aud != client_id:
                raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Google token client ID mismatch")

        return payload
    except httpx.RequestError:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Unable to reach Google verification service. Check connection."
        )


# ─── Email / Password Auth (Fallback) ────────────────────────────────────────

@router.post("/register", response_model=Token, status_code=status.HTTP_201_CREATED)
async def register(user_in: UserRegister, db: AsyncSession = Depends(get_db)):
    result = await db.execute(select(User).where(User.email == user_in.email))
    if result.scalars().first():
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Email already registered")

    user = User(
        email=user_in.email,
        hashed_password=get_password_hash(user_in.password),
        locale=user_in.locale,
        timezone=user_in.timezone,
    )
    db.add(user)
    await db.commit()
    await db.refresh(user)

    return Token(
        access_token=create_access_token(subject=user.id),
        refresh_token=create_refresh_token(subject=user.id),
    )


@router.post("/login", response_model=Token)
async def login(user_in: UserLogin, db: AsyncSession = Depends(get_db)):
    result = await db.execute(select(User).where(User.email == user_in.email))
    user = result.scalars().first()
    if not user or not user.hashed_password or not verify_password(user_in.password, user.hashed_password):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Incorrect email or password")

    return Token(
        access_token=create_access_token(subject=user.id),
        refresh_token=create_refresh_token(subject=user.id),
    )


# ─── Token Refresh ───────────────────────────────────────────────────────────

@router.post("/refresh", response_model=Token)
async def refresh_token(refresh_in: TokenRefresh, db: AsyncSession = Depends(get_db)):
    payload = decode_token(refresh_in.refresh_token)
    user_id = payload.get("sub")
    if not user_id or payload.get("type") != "refresh":
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid or expired refresh token")

    result = await db.execute(select(User).where(User.id == user_id))
    user = result.scalars().first()
    if not user:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="User not found")

    return Token(
        access_token=create_access_token(subject=user.id),
        refresh_token=create_refresh_token(subject=user.id),
    )


# ─── User Profile ─────────────────────────────────────────────────────────────

@router.get("/me", response_model=UserResponse)
async def get_me(current_user: User = Depends(get_current_user)):
    return current_user
