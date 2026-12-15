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

MODEL_CKPT = os.getenv("VIFARM_AI_CKPT", "outputs/runs/convnext_base/best.pt")
CALIB_JSON = os.getenv("VIFARM_AI_CALIB", "outputs/runs/convnext_base/calib_lr.json")
MODEL_NAME = os.getenv("VIFARM_AI_MODEL", "convnext_base")
DEV_FALLBACK = os.getenv("VIFARM_AI_DEV_FALLBACK", "true").lower() == "true"

app = FastAPI(title="ViFarm AI Service", version="0.1.0")

_runtime: dict[str, Any] = {
    "loaded": False,
    "temperature": 1.0,
    "model": None,
    "transform": None,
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
    calib_path = Path(CALIB_JSON)
    if calib_path.is_file():
        data = json.loads(calib_path.read_text(encoding="utf-8"))
        _runtime["temperature"] = float(data.get("temperature", 1.0))

    ckpt_path = Path(MODEL_CKPT)
    if not ckpt_path.is_file():
        _runtime["model_version"] = f"{MODEL_NAME}-dev-fallback" if DEV_FALLBACK else f"{MODEL_NAME}-missing"
        return

    import timm
    import torch
    from torchvision import transforms

    device = "cuda" if torch.cuda.is_available() else "cpu"
    model = timm.create_model(MODEL_NAME, pretrained=False, num_classes=len(CLASSES))
    state = torch.load(ckpt_path, map_location=device)
    if isinstance(state, dict) and "model" in state:
        state = state["model"]
    model.load_state_dict(state)
    model.to(device).eval()

    _runtime["model"] = model
    _runtime["device"] = device
    _runtime["transform"] = transforms.Compose(
        [
            transforms.Resize((224, 224)),
            transforms.ToTensor(),
            transforms.Normalize(mean=[0.485, 0.456, 0.406], std=[0.229, 0.224, 0.225]),
        ]
    )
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
        image = Image.open(io.BytesIO(raw)).convert("RGB")
    except Exception as exc:
        raise HTTPException(status_code=400, detail="Invalid image format") from exc

    if _runtime["loaded"] and _runtime["model"] is not None:
        import torch

        tensor = _runtime["transform"](image).unsqueeze(0).to(_runtime["device"])
        with torch.no_grad():
            logits = _runtime["model"](tensor).squeeze(0).cpu().numpy()
        probs = _softmax(logits, _runtime["temperature"])
        class_scores = {cls: round(float(probs[idx]), 5) for idx, cls in enumerate(CLASSES)}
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
        "inferredAt": datetime.now(timezone.utc).isoformat(),
    }
