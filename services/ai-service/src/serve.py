"""FastAPI inference server for ViFarm tomato leaf disease classification (10 classes)."""
from __future__ import annotations

import io
import json
import os
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import numpy as np
from fastapi import FastAPI, File, HTTPException, UploadFile
from PIL import Image

CLASSES = [
    "late_blight",
    "early_blight",
    "bacterial_spot",
    "tylcv",
    "spider_mite",
    "leaf_mold",
    "septoria",
    "target_spot",
    "healthy",
    "other",
]

MODEL_CKPT = os.getenv("VIFARM_AI_CKPT", "models/convnext_base/best_fp16.pt")
CALIB_JSON = os.getenv("VIFARM_AI_CALIB", "models/convnext_base/calib_lr.json")
SERVICE_ROOT = Path(__file__).resolve().parents[1]
MODEL_NAME = os.getenv("VIFARM_AI_MODEL", "convnext_base")
DEV_FALLBACK = os.getenv("VIFARM_AI_DEV_FALLBACK", "false").lower() == "true"

app = FastAPI(title="ViFarm AI Service", version="0.1.0")

_runtime: dict[str, Any] = {
    "loaded": False,
    "temperature": 1.0,
    "predictor": None,
    "device": "cpu",
    "model_version": f"{MODEL_NAME}-unloaded",
}


def _softmax(logits: np.ndarray, temperature: float) -> np.ndarray:
    scaled = logits / max(temperature, 1e-3)
    shifted = scaled - np.max(scaled)
    exp = np.exp(shifted)
    return exp / np.sum(exp)


@app.on_event("startup")
def load_model() -> None:
    calib_path = SERVICE_ROOT / CALIB_JSON
    if calib_path.is_file():
        data = json.loads(calib_path.read_text(encoding="utf-8"))
        _runtime["temperature"] = float(data.get("temperature", 1.0))

    ckpt_path = SERVICE_ROOT / MODEL_CKPT
    if not ckpt_path.is_file():
        _runtime["model_version"] = f"{MODEL_NAME}-dev-fallback" if DEV_FALLBACK else f"{MODEL_NAME}-missing"
        return

    import sys

    import torch

    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from predict import Predictor   # same preprocessing as training

    device = "cuda" if torch.cuda.is_available() else "cpu"
    _runtime["predictor"] = Predictor(device=device, ckpt=ckpt_path, calib=calib_path)
    _runtime["device"] = device
    _runtime["loaded"] = True
    _runtime["model_version"] = f"{MODEL_NAME}-calib-v1"


@app.get("/health")
def health() -> dict[str, Any]:
    return {
        "status": "ok",
        "modelLoaded": _runtime["loaded"],
        "devFallback": DEV_FALLBACK,
        "modelVersion": _runtime["model_version"],
        "temperature": _runtime["temperature"],
    }


def _fallback_scores(filename: str) -> dict[str, float]:
    lower = filename.lower()
    scores = {cls: 0.02 for cls in CLASSES}
    if "late" in lower or "moc" in lower:
        scores["late_blight"] = 0.84
    elif "early" in lower or "vong" in lower:
        scores["early_blight"] = 0.83
    elif "tylcv" in lower or "xoan" in lower:
        scores["tylcv"] = 0.86
    elif "septoria" in lower or "dom" in lower:
        scores["septoria"] = 0.82
    else:
        scores["healthy"] = 0.82
    total = sum(scores.values())
    return {k: round(v / total, 5) for k, v in scores.items()}


@app.post("/predict")
async def predict(file: UploadFile = File(...)) -> dict[str, Any]:
    raw = await file.read()
    if not raw:
        raise HTTPException(status_code=400, detail="Empty image file")
    try:
        image = Image.open(io.BytesIO(raw))
        image.verify()
        image = Image.open(io.BytesIO(raw))
    except Exception as exc:
        raise HTTPException(status_code=400, detail="Invalid image format") from exc

    evidence = None
    if _runtime["loaded"] and _runtime["predictor"] is not None:
        out = _runtime["predictor"](image)
        class_scores = {cls: round(float(out["probs"][cls]), 5) for cls in CLASSES}
        evidence = out["evidence"]
    elif DEV_FALLBACK:
        class_scores = _fallback_scores(file.filename or "leaf.jpg")
    else:
        raise HTTPException(status_code=503, detail="Model checkpoint is not loaded")

    predicted_class = max(class_scores, key=lambda k: class_scores[k])
    confidence = class_scores[predicted_class]
    return {
        "modelVersion": _runtime["model_version"],
        "predictedClass": predicted_class,
        "confidence": confidence,
        "classScores": class_scores,
        "evidence": evidence,
        "inferredAt": datetime.now(timezone.utc).isoformat(),
    }
