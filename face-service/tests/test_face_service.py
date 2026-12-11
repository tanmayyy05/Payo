from fastapi.testclient import TestClient

from app.config import settings
from app.main import app

client = TestClient(app)
AUTH_HEADERS = {"X-Payo-Service-Token": settings.service_token}


def test_health_reports_no_raw_media_retention():
    res = client.get("/health")
    assert res.status_code == 200
    data = res.json()
    assert data["status"] == "UP"
    assert data["retainRawMedia"] is False


def test_extract_rejects_missing_service_token():
    res = client.post("/api/v1/extract-template", json={"frames": ["SIM_FRAME:USER_A"]})
    assert res.status_code == 401


def test_extract_and_verify_matching_and_spoof_rejection():
    enroll_res = client.post(
        "/api/v1/extract-template",
        headers=AUTH_HEADERS,
        json={"frames": ["SIM_FRAME:USER_A:FRAME1", "SIM_FRAME:USER_A:FRAME2"]},
    )
    assert enroll_res.status_code == 200
    enroll_data = enroll_res.json()
    assert enroll_data["ok"] is True
    assert enroll_data["livenessResult"] == "PASS"
    embedding = enroll_data["embedding"]
    assert len(embedding) == 64

    # Valid live match
    match_res = client.post(
        "/api/v1/verify",
        headers=AUTH_HEADERS,
        json={
            "frames": ["SIM_FRAME:USER_A:FRAME1", "SIM_FRAME:USER_A:FRAME2"],
            "candidates": [{"enrollmentId": "enr-1", "embedding": embedding}],
        },
    )
    assert match_res.status_code == 200
    assert match_res.json()["result"] == "MATCH"
    assert match_res.json()["matchedEnrollmentId"] == "enr-1"

    # Unknown person
    mismatch_res = client.post(
        "/api/v1/verify",
        headers=AUTH_HEADERS,
        json={
            "frames": ["SIM_FRAME:USER_B:FRAME1", "SIM_FRAME:USER_B:FRAME2"],
            "candidates": [{"enrollmentId": "enr-1", "embedding": embedding}],
        },
    )
    assert mismatch_res.status_code == 200
    assert mismatch_res.json()["result"] == "NO_MATCH"
    assert mismatch_res.json()["matchedEnrollmentId"] is None

    # Spoof rejection
    spoof_res = client.post(
        "/api/v1/verify",
        headers=AUTH_HEADERS,
        json={
            "frames": ["SIM_FRAME:SPOOF"],
            "candidates": [{"enrollmentId": "enr-1", "embedding": embedding}],
        },
    )
    assert spoof_res.status_code == 200
    assert spoof_res.json()["result"] == "LIVENESS_FAILED"
    assert spoof_res.json()["matchedEnrollmentId"] is None


def test_static_photo_replay_rejected_on_decoded_frames():
    # Minimal valid 1x1 PNG base64 repeated identically twice triggers static replay detection
    tiny_png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII="
    res = client.post(
        "/api/v1/verify",
        headers=AUTH_HEADERS,
        json={"frames": [tiny_png, tiny_png], "candidates": []},
    )
    assert res.status_code == 200
    assert res.json()["result"] == "LIVENESS_FAILED"
    assert "replay" in res.json()["reason"].lower()
