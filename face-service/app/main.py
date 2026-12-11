from typing import List, Optional

from fastapi import FastAPI, Header, HTTPException, status
from pydantic import BaseModel, Field

from app.config import settings
from app.engine import OpenCvFaceEngine

app = FastAPI(
    title="Payo Internal Face Verification Service (Sandbox)",
    version="0.1.0-sandbox",
    docs_url="/docs",
)

engine = OpenCvFaceEngine()


def require_service_token(x_payo_service_token: Optional[str]) -> None:
    if not x_payo_service_token or x_payo_service_token != settings.service_token:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid internal service token",
        )


class ExtractTemplateRequest(BaseModel):
    frames: List[str] = Field(..., min_length=1, max_length=5)


class ExtractTemplateResponse(BaseModel):
    ok: bool
    livenessResult: str
    modelVersion: str
    reason: str
    embedding: Optional[List[float]] = None


class CandidateTemplate(BaseModel):
    enrollmentId: str
    embedding: List[float]


class VerifyRequest(BaseModel):
    frames: List[str] = Field(..., min_length=1, max_length=5)
    candidates: List[CandidateTemplate] = Field(default_factory=list)


class VerifyResponse(BaseModel):
    result: str
    livenessResult: str
    modelVersion: str
    matchedEnrollmentId: Optional[str] = None
    reason: str


@app.get("/health")
def health():
    return {
        "status": "UP",
        "service": "payo-face-service",
        "modelVersion": settings.model_version,
        "retainRawMedia": settings.retain_raw_media,
    }


@app.post("/api/v1/extract-template", response_model=ExtractTemplateResponse)
def extract_template(
    body: ExtractTemplateRequest,
    x_payo_service_token: Optional[str] = Header(default=None),
):
    require_service_token(x_payo_service_token)
    outcome = engine.extract_embedding(body.frames)
    return ExtractTemplateResponse(
        ok=outcome.ok,
        livenessResult=outcome.liveness_result,
        modelVersion=settings.model_version,
        reason=outcome.reason,
        embedding=outcome.embedding,
    )


@app.post("/api/v1/verify", response_model=VerifyResponse)
def verify(
    body: VerifyRequest,
    x_payo_service_token: Optional[str] = Header(default=None),
):
    require_service_token(x_payo_service_token)
    candidates = [(c.enrollmentId, c.embedding) for c in body.candidates]
    outcome = engine.verify(body.frames, candidates)
    return VerifyResponse(
        result=outcome.result,
        livenessResult=outcome.liveness_result,
        modelVersion=settings.model_version,
        matchedEnrollmentId=outcome.matched_enrollment_id,
        reason=outcome.reason,
    )
