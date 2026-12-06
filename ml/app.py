"""
FastAPI ML Inference Service (:8090) for Lokvanta.

Exposes:
- GET  /health
- POST /internal/ml/predict-complaint
"""

from __future__ import annotations

import os
from pathlib import Path
import joblib
from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

MODEL_PATH = Path(__file__).resolve().parent / "model.joblib"
INTERNAL_KEY = os.getenv("INTERNAL_ML_KEY", "")

app = FastAPI(title="Lokvanta ML Service", version="0.1.0")
model = joblib.load(MODEL_PATH) if MODEL_PATH.exists() else None


class PredictRequest(BaseModel):
    text: str = Field(..., min_length=3, max_length=2000)


@app.get("/health")
def health() -> dict:
    return {"ok": model is not None, "modelLoaded": model is not None}


@app.post("/internal/ml/predict-complaint")
def predict_complaint(
    req: PredictRequest,
    x_internal_ml_key: str | None = Header(default=None),
) -> dict:
    if INTERNAL_KEY and x_internal_ml_key != INTERNAL_KEY:
        raise HTTPException(status_code=401, detail="Invalid internal ML key")
    if model is None:
        raise HTTPException(status_code=503, detail="Model not loaded")

    probs = model.predict_proba([req.text])[0]
    idx = int(probs.argmax())
    return {
        "department": str(model.classes_[idx]),
        "confidence": round(float(probs[idx]), 4),
    }
