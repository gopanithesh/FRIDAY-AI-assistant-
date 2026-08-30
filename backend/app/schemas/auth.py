from pydantic import BaseModel, EmailStr, field_validator
from datetime import datetime
import re

class UserRegister(BaseModel):
    email: EmailStr
    password: str
    locale: str = "en-US"
    timezone: str = "UTC"

class UserLogin(BaseModel):
    email: EmailStr
    password: str

class OtpRequest(BaseModel):
    phone_number: str

    @field_validator("phone_number")
    @classmethod
    def validate_phone(cls, v: str) -> str:
        cleaned = re.sub(r"[\s\-\(\)]", "", v)
        if not re.match(r"^\+?[1-9]\d{6,14}$", cleaned):
            raise ValueError("Invalid phone number format. Please provide a valid number with country code (e.g. +1234567890).")
        return cleaned

class OtpVerify(BaseModel):
    phone_number: str
    code: str

    @field_validator("code")
    @classmethod
    def validate_code(cls, v: str) -> str:
        s = v.strip()
        if not s.isdigit() or len(s) != 6:
            raise ValueError("OTP must be exactly 6 digits.")
        return s

class GoogleAuthRequest(BaseModel):
    id_token: str

class Token(BaseModel):
    access_token: str
    refresh_token: str
    token_type: str = "bearer"

class TokenRefresh(BaseModel):
    refresh_token: str

class TokenData(BaseModel):
    user_id: str | None = None

class UserResponse(BaseModel):
    id: str
    email: str | None = None
    phone_number: str | None = None
    display_name: str | None = None
    locale: str = "en-US"
    timezone: str = "UTC"
    created_at: datetime

    class Config:
        from_attributes = True
