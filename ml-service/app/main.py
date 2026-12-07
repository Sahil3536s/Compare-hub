import asyncio
import logging
import math
import time
from typing import Any

from fastapi import FastAPI, HTTPException, Request
from fastapi.encoders import jsonable_encoder
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

from app.config import (
    INFERENCE_TIMEOUT_SECONDS,
    ML_SERVICE_HOST,
    ML_SERVICE_PORT,
)
from app.predictor import PricePredictor
from app.schemas import (
    SCHEMA_VERSION,
    HealthResponse,
    PredictionRequest,
    PredictionResponse,
    PredictionStatus,
    LegacyPredictionResponse,
)

if not logging.getLogger().handlers:
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
    )

logger = logging.getLogger("comparehub.ml.api")

app = FastAPI(
    title="CompareHub ML Service",
    description=(
        "Price prediction microservice for CompareHub. "
        "Predicts estimated product prices for the next day "
        "using historical price data."
    ),
    version="1.0.0",
    docs_url="/docs",
    redoc_url="/redoc",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["GET", "POST"],
    allow_headers=["Content-Type"],
)

predictor = PricePredictor()


def _sanitize_for_json(value: Any) -> Any:
    if isinstance(value, float) and not math.isfinite(value):
        return str(value)
    if isinstance(value, dict):
        return {k: _sanitize_for_json(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [_sanitize_for_json(v) for v in value]
    return value


@app.exception_handler(RequestValidationError)
async def validation_exception_handler(
    request: Request, exc: RequestValidationError
) -> JSONResponse:
    sanitized_errors = _sanitize_for_json(exc.errors())
    error_locs = [err.get("loc") for err in sanitized_errors]
    logger.warning(
        "Request validation failed path=%s error_count=%d locations=%s",
        request.url.path,
        len(sanitized_errors),
        error_locs,
    )
    return JSONResponse(
        status_code=422,
        content={
            "schema_version": SCHEMA_VERSION,
            "status": PredictionStatus.ERROR.value,
            "error": "VALIDATION_ERROR",
            "message": "Invalid request payload.",
            "detail": jsonable_encoder(sanitized_errors),
        },
    )


@app.exception_handler(Exception)
async def unhandled_exception_handler(
    request: Request, exc: Exception
) -> JSONResponse:
    logger.exception("Unhandled internal error on path=%s", request.url.path)
    return JSONResponse(
        status_code=500,
        content={
            "schema_version": SCHEMA_VERSION,
            "status": PredictionStatus.ERROR.value,
            "error": "INTERNAL_SERVER_ERROR",
            "message": "An unexpected internal error occurred while processing the request.",
        },
    )


@app.get(
    "/health",
    response_model=HealthResponse,
    tags=["Operations"],
)
async def health_check() -> HealthResponse:
    loaded = predictor.is_loaded()
    return HealthResponse(
        status="UP" if loaded else "DEGRADED",
        model_loaded=loaded,
        model_name=predictor.model_name if loaded else None,
        model_version=predictor.model_version if loaded else None,
    )


@app.get(
    "/model-info",
    tags=["Operations"],
)
async def model_info() -> dict:
    if not predictor.is_loaded():
        raise HTTPException(
            status_code=503,
            detail="Model not loaded.",
        )

    return {
        "model_name": predictor.model_name,
        "version": predictor.model_version,
        "prediction_horizon_days": 1,
        "feature_count": 4,
        "features": [
            "current_price",
            "previous_price",
            "7_day_average",
            "price_change",
        ],
    }


async def _run_prediction(request: PredictionRequest) -> PredictionResponse:
    points = [p.model_dump() for p in request.price_points]
    start_time = time.monotonic()
    try:
        return await asyncio.wait_for(
            asyncio.to_thread(predictor.predict, request.product_id, points),
            timeout=INFERENCE_TIMEOUT_SECONDS,
        )
    except asyncio.TimeoutError:
        duration_ms = round((time.monotonic() - start_time) * 1000.0, 2)
        logger.error(
            "Inference wait timed out product_id=%s timeout_seconds=%.2f duration_ms=%.2f",
            request.product_id,
            INFERENCE_TIMEOUT_SECONDS,
            duration_ms,
        )
        return PredictionResponse(
            schema_version=SCHEMA_VERSION,
            status=PredictionStatus.ERROR,
            product_id=request.product_id,
            inference_duration_ms=duration_ms,
            message="Prediction timed out before completion.",
        )


@app.post(
    "/predict",
    response_model=PredictionResponse,
    tags=["Prediction"],
    summary="Predict product price for the next day",
    description=(
        "Accepts historical price data and returns the predicted "
        "next-day price, expected percentage change, and a "
        "BUY_NOW / WAIT / HOLD recommendation."
    ),
)
async def predict(
    request: PredictionRequest,
) -> PredictionResponse:
    return await _run_prediction(request)


@app.post(
    "/predict-price",
    response_model=LegacyPredictionResponse,
    tags=["Prediction"],
    summary="Predict product price for the next day (Legacy Compatibility)",
    deprecated=True,
)
async def predict_price(
    request: PredictionRequest,
) -> LegacyPredictionResponse:
    res = await _run_prediction(request)
    data = res.model_dump()
    data["predicted_price_7d"] = data.get("predicted_price")
    return LegacyPredictionResponse(**data)


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "app.main:app",
        host=ML_SERVICE_HOST,
        port=ML_SERVICE_PORT,
        reload=False,
    )
