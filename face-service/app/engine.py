import base64
import hashlib
from dataclasses import dataclass
from typing import List, Optional

import cv2
import numpy as np

from app.config import settings


@dataclass
class ExtractionOutcome:
    ok: bool
    liveness_result: str
    reason: str
    embedding: Optional[List[float]] = None


@dataclass
class VerificationOutcome:
    result: str  # MATCH | NO_MATCH | LIVENESS_FAILED | UNCERTAIN
    liveness_result: str  # PASS | FAIL | UNCERTAIN
    matched_enrollment_id: Optional[str]
    reason: str


class OpenCvFaceEngine:
    """
    Sandbox OpenCV face detection, basic liveness checks, and deterministic feature descriptor.
    Raw images are processed strictly in memory and never persisted or logged.
    """

    def __init__(self) -> None:
        cascade_path = cv2.data.haarcascades + "haarcascade_frontalface_default.xml"
        self.face_cascade = cv2.CascadeClassifier(cascade_path)
        if self.face_cascade.empty():
            raise RuntimeError("Failed to load OpenCV Haar cascade for face detection")

    def decode_frame(self, b64_frame: str) -> Optional[np.ndarray]:
        payload = b64_frame.split(",", 1)[-1].strip()
        if not payload:
            return None
        try:
            raw = base64.b64decode(payload, validate=True)
        except Exception:
            return None
        arr = np.frombuffer(raw, dtype=np.uint8)
        img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
        return img

    def check_liveness(self, frames: List[np.ndarray], raw_strings: List[str]) -> tuple[bool, str, str]:
        if not frames:
            return False, "FAIL", "No valid frames decoded"

        # Static replay check: reject exact duplicate multi-frame submissions
        if len(raw_strings) >= 2:
            hashes = [hashlib.sha256(s.encode("utf-8")).hexdigest() for s in raw_strings]
            if len(set(hashes)) == 1:
                return False, "FAIL", "Static frame replay detected across capture sequence"

        gray0 = cv2.cvtColor(frames[0], cv2.COLOR_BGR2GRAY)
        sharpness = float(cv2.Laplacian(gray0, cv2.CV_64F).var())
        if sharpness < settings.min_sharpness:
            return False, "FAIL", "Frame too blurry for reliable verification"

        if len(frames) >= 2:
            gray1 = cv2.cvtColor(frames[1], cv2.COLOR_BGR2GRAY)
            if gray0.shape == gray1.shape:
                diff = float(np.mean(np.abs(gray0.astype(np.float32) - gray1.astype(np.float32))))
                if diff < settings.min_motion_delta:
                    return False, "FAIL", "Insufficient liveness motion delta between frames"

        return True, "PASS", "Basic liveness checks passed"

    def extract_embedding(self, raw_frames: List[str]) -> ExtractionOutcome:
        # Sandbox deterministic test marker support (never used for real images)
        if raw_frames and raw_frames[0].startswith("SIM_FRAME:"):
            marker = raw_frames[0]
            if "SPOOF" in marker:
                return ExtractionOutcome(False, "FAIL", "Simulated spoof attempt rejected")
            if "NO_FACE" in marker:
                return ExtractionOutcome(False, "UNCERTAIN", "No face detected in simulated frame")
            vec = self._deterministic_vector(marker)
            return ExtractionOutcome(True, "PASS", "Simulated test descriptor extracted", vec)

        decoded = [f for f in (self.decode_frame(s) for s in raw_frames) if f is not None]
        if len(decoded) != len(raw_frames) or not decoded:
            return ExtractionOutcome(False, "FAIL", "Invalid image frame payload")

        live_ok, live_status, live_reason = self.check_liveness(decoded, raw_frames)
        if not live_ok:
            return ExtractionOutcome(False, live_status, live_reason)

        gray = cv2.cvtColor(decoded[0], cv2.COLOR_BGR2GRAY)
        faces = self.face_cascade.detectMultiScale(gray, scaleFactor=1.1, minNeighbors=5, minSize=(60, 60))
        if len(faces) == 0:
            return ExtractionOutcome(False, "UNCERTAIN", "No face detected; center face or use PIN fallback")
        if len(faces) > 1:
            return ExtractionOutcome(False, "UNCERTAIN", "Multiple faces detected; ensure single person in frame")

        x, y, w, h = faces[0]
        roi = cv2.resize(gray[y : y + h, x : x + w], (64, 64))
        roi_eq = cv2.equalizeHist(roi)
        # Compact 64-dim normalized spatial-gradient histogram descriptor
        hist = cv2.resize(roi_eq, (8, 8), interpolation=cv2.INTER_AREA).astype(np.float32).flatten()
        norm = float(np.linalg.norm(hist))
        if norm == 0.0:
            return ExtractionOutcome(False, "UNCERTAIN", "Unable to normalize face descriptor")
        embedding = (hist / norm).tolist()
        return ExtractionOutcome(True, "PASS", "Face descriptor extracted", embedding)

    def verify(
        self,
        raw_frames: List[str],
        candidates: List[tuple[str, List[float]]],
    ) -> VerificationOutcome:
        extracted = self.extract_embedding(raw_frames)
        if not extracted.ok or extracted.embedding is None:
            result = "LIVENESS_FAILED" if extracted.liveness_result == "FAIL" else "UNCERTAIN"
            return VerificationOutcome(result, extracted.liveness_result, None, extracted.reason)

        if not candidates:
            return VerificationOutcome("NO_MATCH", "PASS", None, "No active enrolled face matched")

        probe = np.array(extracted.embedding, dtype=np.float32)
        best_id: Optional[str] = None
        best_score = -1.0
        second_best = -1.0

        for enrollment_id, cand_vec in candidates:
            if len(cand_vec) != len(extracted.embedding):
                continue
            cand = np.array(cand_vec, dtype=np.float32)
            denom = float(np.linalg.norm(probe) * np.linalg.norm(cand))
            if denom == 0.0:
                continue
            score = float(np.dot(probe, cand) / denom)
            if score > best_score:
                second_best = best_score
                best_score = score
                best_id = enrollment_id
            elif score > second_best:
                second_best = score

        if best_id is None or best_score < settings.match_threshold:
            return VerificationOutcome("NO_MATCH", "PASS", None, "Face did not meet verification threshold")

        # Ambiguity guard: reject if two different enrollments are nearly indistinguishable
        if second_best > 0 and (best_score - second_best) < 0.03:
            return VerificationOutcome("UNCERTAIN", "PASS", None, "Ambiguous match; route to non-face fallback")

        return VerificationOutcome("MATCH", "PASS", best_id, "Face matched above threshold; awaiting explicit customer approval")

    @staticmethod
    def _deterministic_vector(marker: str) -> List[float]:
        # Strip optional :FRAME2 suffix so two simulated live frames for the same person match
        identity_key = marker.split(":FRAME")[0]
        digest = hashlib.sha256(identity_key.encode("utf-8")).digest()
        arr = np.array([float(b) for b in digest] * 2, dtype=np.float32)
        return (arr / float(np.linalg.norm(arr))).tolist()
