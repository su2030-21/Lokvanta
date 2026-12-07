"""
FastAPI ML Inference Service (:8090) for Lokvanta.

Exposes:
- GET  /health
- POST /internal/ml/predict-complaint   (requires X-Internal-ML-Key)

INTERNAL_ML_KEY is mandatory: the service refuses to start without it.
"""

from __future__ import annotations

import hashlib
import hmac
import json
import logging
import os
from pathlib import Path
import joblib
from fastapi import FastAPI, Header, HTTPException
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

log = logging.getLogger("lokvanta.ml")
MODEL_PATH = Path(__file__).resolve().parent / "model.joblib"
META_PATH = Path(__file__).resolve().parent / "model.meta.json"
INTERNAL_KEY = os.getenv("INTERNAL_ML_KEY", "")
if len(INTERNAL_KEY) < 16:
    raise RuntimeError("INTERNAL_ML_KEY must be set (>= 16 chars); refusing to start an unauthenticated ML service")

app = FastAPI(title="Lokvanta ML Service", version="0.1.0")


def load_model():
    """joblib is pickle (code execution), so the file is loaded only if its SHA-256 matches the pinned one.

    The pin is MODEL_SHA256 if set, else modelSha256 from the committed model.meta.json written by train.py.
    """
    if not MODEL_PATH.exists() or not META_PATH.exists():
        log.error("model.joblib or model.meta.json missing")
        return None, None
    meta = json.loads(META_PATH.read_text(encoding="utf-8"))
    pinned = os.getenv("MODEL_SHA256") or meta.get("modelSha256", "")
    actual = hashlib.sha256(MODEL_PATH.read_bytes()).hexdigest()
    if not hmac.compare_digest(actual, pinned):
        log.error("model.joblib SHA-256 does not match the pinned value; refusing to load it")
        return None, None
    return joblib.load(MODEL_PATH), meta


model, meta = load_model()
MODEL_VERSION = (meta or {}).get("modelVersion", "none")


class PredictRequest(BaseModel):
    text: str = Field(..., min_length=3, max_length=2000)


@app.get("/health")
def health():
    """503 when the model is missing or failed its checksum, so the platform health check catches it."""
    body = {"ok": model is not None, "modelLoaded": model is not None, "modelVersion": MODEL_VERSION}
    return JSONResponse(body, status_code=200 if model is not None else 503)


@app.post("/internal/ml/predict-complaint")
def predict_complaint(
    req: PredictRequest,
    x_internal_ml_key: str | None = Header(default=None),
) -> dict:
    if not hmac.compare_digest((x_internal_ml_key or "").encode(), INTERNAL_KEY.encode()):
        raise HTTPException(status_code=401, detail="Invalid internal ML key")
    if model is None:
        raise HTTPException(status_code=503, detail="Model not loaded")

    probs = model.predict_proba([req.text])[0]
    order = probs.argsort()[::-1]
    return {
        "department": str(model.classes_[order[0]]),
        "confidence": round(float(probs[order[0]]), 4),
        "margin": round(float(probs[order[0]] - probs[order[1]]), 4),
        "modelVersion": MODEL_VERSION,
    }
