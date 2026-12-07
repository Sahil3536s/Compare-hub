import math
import re
from datetime import date as dt_date
from enum import Enum
from typing import List, Optional

from pydantic import BaseModel, field_validator


SCHEMA_VERSION = "1.0"
ISO_DATE_PATTERN = re.compile(r"^\d{4}-\d{2}-\d{2}$")


class PricePoint(BaseModel):
    date: str
    price: float
    merchant: Optional[str] = None

    @field_validator("date")
    @classmethod
    def date_must_be_strict_iso(cls, v: str) -> str:
        if not isinstance(v, str) or not ISO_DATE_PATTERN.fullmatch(v):
            raise ValueError("Date must strictly match ISO format YYYY-MM-DD")
        try:
            dt_date.fromisoformat(v)
        except ValueError as exc:
            raise ValueError(f"Invalid calendar date '{v}': {exc}") from exc
        return v

    @field_validator("price")
    @classmethod
    def price_must_be_positive(cls, v: float) -> float:
        if not math.isfinite(v) or v <= 0:
            raise ValueError("Price must be a finite number greater than zero")
        return v


class PredictionRequest(BaseModel):
    schema_version: Optional[str] = SCHEMA_VERSION
    product_id: int
    price_points: List[PricePoint]

    @field_validator("schema_version")
    @classmethod
    def validate_schema_version(cls, v: Optional[str]) -> str:
        if v is None:
            return SCHEMA_VERSION
        if v != SCHEMA_VERSION:
            raise ValueError(
                f"Unsupported schema_version '{v}'. Supported version: '{SCHEMA_VERSION}'."
            )
        return v

    @field_validator("product_id", mode="before")
    @classmethod
    def reject_bool_product_id(cls, v):
        if isinstance(v, bool):
            raise ValueError("product_id must be a positive integer")
        return v

    @field_validator("product_id")
    @classmethod
    def product_id_must_be_positive(cls, v: int) -> int:
        if v <= 0:
            raise ValueError("product_id must be a positive integer")
        return v

    @field_validator("price_points")
    @classmethod
    def price_points_must_not_be_empty(cls, v: List[PricePoint]) -> List[PricePoint]:
        if not v:
            raise ValueError("price_points list must not be empty")
        return v


class ConfidenceLevel(str, Enum):
    HIGH = "HIGH"
    MEDIUM = "MEDIUM"
    LOW = "LOW"


class Recommendation(str, Enum):
    BUY_NOW = "BUY_NOW"
    WAIT = "WAIT"
    HOLD = "HOLD"


class PredictionStatus(str, Enum):
    SUCCESS = "SUCCESS"
    INSUFFICIENT_DATA = "INSUFFICIENT_DATA"
    STALE_DATA = "STALE_DATA"
    MODEL_NOT_LOADED = "MODEL_NOT_LOADED"
    ERROR = "ERROR"


class PredictionResponse(BaseModel):
    model_config = {"protected_namespaces": ()}

    schema_version: str = SCHEMA_VERSION
    status: PredictionStatus
    product_id: Optional[int] = None

    current_price: Optional[float] = None
    predicted_price: Optional[float] = None
    predicted_change: Optional[float] = None
    predicted_change_percent: Optional[float] = None

    recommendation: Optional[Recommendation] = None
    recommendation_reason: Optional[str] = None

    prediction_lower_bound: Optional[float] = None
    prediction_upper_bound: Optional[float] = None
    prediction_spread: Optional[float] = None
    confidence_level: Optional[ConfidenceLevel] = None
    limitations: Optional[List[str]] = None

    model_name: Optional[str] = None
    model_version: Optional[str] = None

    data_points_used: Optional[int] = None
    inference_duration_ms: Optional[float] = None
    message: Optional[str] = None


class LegacyPredictionResponse(PredictionResponse):
    """Isolated legacy response schema for /predict-price backwards compatibility."""
    predicted_price_7d: Optional[float] = None
    confidence_label: Optional[str] = None
    predicted_price_low: Optional[float] = None
    predicted_price_high: Optional[float] = None
    deal_quality: Optional[str] = None


class HealthResponse(BaseModel):
    model_config = {"protected_namespaces": ()}

    status: str
    model_loaded: bool
    model_name: Optional[str] = None
    model_version: Optional[str] = None
