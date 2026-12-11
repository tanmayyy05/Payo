import os
from dataclasses import dataclass


@dataclass(frozen=True)
class Settings:
    service_token: str = os.getenv("PAYO_FACE_SERVICE_TOKEN", "dev-internal-face-token-2026")
    match_threshold: float = float(os.getenv("PAYO_FACE_MATCH_THRESHOLD", "0.85"))
    min_sharpness: float = float(os.getenv("PAYO_FACE_SHARPNESS_MIN", "15.0"))
    min_motion_delta: float = float(os.getenv("PAYO_FACE_MIN_MOTION_DELTA", "0.5"))
    retain_raw_media: bool = False
    model_version: str = "opencv-haar-lbp-sandbox-v1"


settings = Settings()
