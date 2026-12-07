import logging
import time
from datetime import date, datetime, timezone
from typing import List, Dict, Any, Optional

import joblib
import numpy as np
import pandas as pd

from app.config import (
    MODEL_PATH,
    MIN_HISTORY_POINTS,
    MAX_HISTORY_AGE_DAYS,
    BUY_WAIT_THRESHOLD_PCT,
)

from app.feature_engineering import (
    analyze_and_clean_price_points,
    build_features_from_price_points,
    FEATURE_COLUMNS,
)

from app.schemas import (
    SCHEMA_VERSION,
    ConfidenceLevel,
    PredictionResponse,
    PredictionStatus,
    Recommendation,
)


EXPECTED_FEATURE_COUNT = len(FEATURE_COLUMNS)
HIGH_CONFIDENCE_MAX_SPREAD_PCT = 2.0
MEDIUM_CONFIDENCE_MAX_SPREAD_PCT = 5.0
HIGH_CONFIDENCE_MIN_UNIQUE_POINTS = 30

MODEL_LIMITATIONS: List[str] = [
    "Next-day (t+1) price estimator only; does not forecast multi-week or long-term price trajectories.",
    "Relies exclusively on historical daily price features (current price, previous price, 7-day average, and 1-day price change).",
    "Does not account for flash sales, stockouts, sudden merchant changes, or external market events.",
    "Prediction bounds and spread reflect Random Forest tree disagreement, not a statistically calibrated confidence interval or error guarantee.",
    "Uses the temporary Review 2 baseline model pending confirmation of Dinesh's final Review 3 artifact.",
]

logger = logging.getLogger("comparehub.ml.predictor")


class PricePredictor:

    def __init__(self) -> None:
        self.model = None
        # Temporary Review 2 development baseline until final Review 3 artifact is confirmed.
        self.model_name = "Review 2 Price Prediction Model"
        self.model_version = "1.0"
        self.model_load_error: Optional[str] = None
        self._load()

    @staticmethod
    def _validate_model_contract(loaded_model: Any) -> None:
        """
        Validate that the loaded model artifact satisfies the expected
        four-feature contract (count, exact feature names, and exact order).
        Raises ValueError on any incompatibility without reordering or inventing features.
        """
        if loaded_model is None or not callable(getattr(loaded_model, "predict", None)):
            raise ValueError("Loaded artifact does not expose a callable predict() method.")

        n_features = getattr(loaded_model, "n_features_in_", None)
        if n_features is None or int(n_features) != EXPECTED_FEATURE_COUNT:
            raise ValueError(
                f"Incompatible model feature count: expected {EXPECTED_FEATURE_COUNT}, "
                f"got {n_features}."
            )

        feature_names = getattr(loaded_model, "feature_names_in_", None)
        if feature_names is None:
            raise ValueError(
                "Incompatible model artifact: missing feature_names_in_ metadata; "
                f"expected exact features {FEATURE_COLUMNS}."
            )

        actual_features = [str(name) for name in feature_names]
        if actual_features != list(FEATURE_COLUMNS):
            raise ValueError(
                f"Incompatible model feature names or ordering: expected {FEATURE_COLUMNS}, "
                f"got {actual_features}."
            )

    def _load(self) -> None:
        self.model = None
        self.model_load_error = None

        try:
            if not MODEL_PATH.exists():
                self.model_load_error = "Configured model artifact was not found."
                logger.warning("ML model artifact missing at path=%s", MODEL_PATH)
                return

            loaded_model = joblib.load(MODEL_PATH)
            self._validate_model_contract(loaded_model)
            self.model = loaded_model
            logger.info(
                "ML model loaded successfully path=%s model_name=%s model_version=%s",
                MODEL_PATH,
                self.model_name,
                self.model_version,
            )

        except ValueError as exc:
            self.model = None
            self.model_load_error = str(exc)
            logger.error("Incompatible ML model artifact at path=%s: %s", MODEL_PATH, exc)
        except Exception:
            self.model = None
            self.model_load_error = "Failed to load the model artifact."
            logger.exception("Unexpected error loading ML model artifact from path=%s", MODEL_PATH)

    def is_loaded(self) -> bool:
        return self.model is not None

    def _compute_prediction_uncertainty(
        self, X: pd.DataFrame, predicted_price: float
    ) -> tuple[Optional[float], Optional[float], Optional[float]]:
        """
        Compute ensemble tree prediction spread from RandomForestRegressor.estimators_.

        Passes an unnamed NumPy array to each DecisionTreeRegressor because scikit-learn
        stores base estimators without feature-name metadata.

        Returns:
            (lower_bound, upper_bound, spread_std) or (None, None, None) if unavailable.
        Note:
            Bounds represent +/- 1 std dev of tree disagreement, not a statistically
            calibrated confidence interval.
        """
        estimators = getattr(self.model, "estimators_", None)
        if not isinstance(estimators, (list, tuple)) or not estimators:
            return None, None, None

        try:
            X_array = X.to_numpy(dtype=float)
            tree_preds = np.array(
                [float(tree.predict(X_array)[0]) for tree in estimators],
                dtype=float,
            )
            if tree_preds.size == 0 or not np.all(np.isfinite(tree_preds)):
                logger.warning("Non-finite tree predictions encountered while computing uncertainty.")
                return None, None, None

            tree_std = float(np.std(tree_preds))
            if not np.isfinite(tree_std):
                return None, None, None

            spread = round(tree_std, 2)
            lower_bound = round(max(0.0, predicted_price - tree_std), 2)
            upper_bound = round(max(lower_bound, predicted_price + tree_std), 2)
            return lower_bound, upper_bound, spread
        except Exception:
            logger.warning("Failed to compute ensemble uncertainty from estimators_.", exc_info=True)
            return None, None, None

    @staticmethod
    def _assess_confidence(
        predicted_price: float,
        prediction_spread: Optional[float],
        unique_points_count: int,
    ) -> Optional[ConfidenceLevel]:
        """
        Derive an ordinal confidence level from relative tree disagreement and
        available unique daily history count.

        Thresholds:
        - HIGH: relative spread <= 2.0% AND >= 30 unique daily observations
        - MEDIUM: relative spread <= 5.0% AND >= MIN_HISTORY_POINTS unique observations
        - LOW: relative spread > 5.0%
        Returns None if ensemble spread cannot be calculated safely.
        """
        if prediction_spread is None or predicted_price <= 0 or not np.isfinite(prediction_spread):
            return None

        spread_pct = (prediction_spread / predicted_price) * 100.0
        if (
            spread_pct <= HIGH_CONFIDENCE_MAX_SPREAD_PCT
            and unique_points_count >= HIGH_CONFIDENCE_MIN_UNIQUE_POINTS
        ):
            return ConfidenceLevel.HIGH
        if spread_pct <= MEDIUM_CONFIDENCE_MAX_SPREAD_PCT:
            return ConfidenceLevel.MEDIUM
        return ConfidenceLevel.LOW

    def _finalize_response(
        self, response: PredictionResponse, start_time: float
    ) -> PredictionResponse:
        duration_ms = round((time.monotonic() - start_time) * 1000.0, 2)
        response.inference_duration_ms = duration_ms

        log_method = (
            logger.info
            if response.status == PredictionStatus.SUCCESS
            else logger.warning
        )
        log_method(
            "Inference completed product_id=%s status=%s data_points_used=%s duration_ms=%.2f",
            response.product_id,
            response.status.value,
            response.data_points_used,
            duration_ms,
        )
        return response

    def predict(
        self,
        product_id: int,
        price_points: List[Dict[str, Any]],
        reference_date: Optional[date] = None,
    ) -> PredictionResponse:

        start_time = time.monotonic()
        logger.info(
            "Inference started product_id=%s raw_points=%d",
            product_id,
            len(price_points),
        )

        _, diagnostics = analyze_and_clean_price_points(price_points)
        unique_count = diagnostics["unique_dates_count"]
        dup_count = diagnostics["duplicate_dates_count"]
        latest_date = diagnostics["latest_date"]
        today = reference_date or datetime.now(timezone.utc).date()

        if latest_date is not None and latest_date > today:
            return self._finalize_response(
                PredictionResponse(
                    schema_version=SCHEMA_VERSION,
                    status=PredictionStatus.ERROR,
                    product_id=product_id,
                    data_points_used=unique_count,
                    message=(
                        f"Invalid price history: latest observation ({latest_date.isoformat()}) "
                        f"is in the future relative to current UTC date ({today.isoformat()})."
                    ),
                ),
                start_time,
            )

        if unique_count < MIN_HISTORY_POINTS:
            dup_note = (
                f" (after consolidating {dup_count} duplicate-date observation(s))"
                if dup_count > 0
                else ""
            )
            return self._finalize_response(
                PredictionResponse(
                    schema_version=SCHEMA_VERSION,
                    status=PredictionStatus.INSUFFICIENT_DATA,
                    product_id=product_id,
                    data_points_used=unique_count,
                    message=(
                        f"Minimum {MIN_HISTORY_POINTS} unique daily price history "
                        f"observations required. Currently have "
                        f"{unique_count}{dup_note}."
                    ),
                ),
                start_time,
            )

        if latest_date is not None:
            age_days = (today - latest_date).days
            if age_days > MAX_HISTORY_AGE_DAYS:
                return self._finalize_response(
                    PredictionResponse(
                        schema_version=SCHEMA_VERSION,
                        status=PredictionStatus.STALE_DATA,
                        product_id=product_id,
                        data_points_used=unique_count,
                        message=(
                            f"Price history is stale: latest observation ({latest_date.isoformat()}) "
                            f"is {age_days} days old, exceeding MAX_HISTORY_AGE_DAYS ({MAX_HISTORY_AGE_DAYS})."
                        ),
                    ),
                    start_time,
                )

        if self.model is None:
            detail = (
                f" ({self.model_load_error})"
                if self.model_load_error
                else ""
            )
            return self._finalize_response(
                PredictionResponse(
                    schema_version=SCHEMA_VERSION,
                    status=PredictionStatus.MODEL_NOT_LOADED,
                    product_id=product_id,
                    message=(
                        "The trained Review 2 price prediction model "
                        f"could not be loaded.{detail}"
                    ),
                ),
                start_time,
            )

        try:
            feature_df = build_features_from_price_points(
                price_points
            )

            if feature_df.empty:
                return self._finalize_response(
                    PredictionResponse(
                        schema_version=SCHEMA_VERSION,
                        status=PredictionStatus.INSUFFICIENT_DATA,
                        product_id=product_id,
                        data_points_used=unique_count,
                        message=(
                            "Could not build the required features "
                            "from the supplied price history."
                        ),
                    ),
                    start_time,
                )

            latest_row = feature_df.iloc[-1]

            current_price = float(
                latest_row["current_price"]
            )

            if current_price <= 0:
                return self._finalize_response(
                    PredictionResponse(
                        schema_version=SCHEMA_VERSION,
                        status=PredictionStatus.ERROR,
                        product_id=product_id,
                        message="Current price must be greater than zero.",
                    ),
                    start_time,
                )

            x_values = []

            for column in FEATURE_COLUMNS:
                value = latest_row[column]

                if value is None or not np.isfinite(float(value)):
                    return self._finalize_response(
                        PredictionResponse(
                            schema_version=SCHEMA_VERSION,
                            status=PredictionStatus.INSUFFICIENT_DATA,
                            product_id=product_id,
                            data_points_used=unique_count,
                            message=f"Missing required feature: {column}",
                        ),
                        start_time,
                    )

                x_values.append(float(value))

            X = pd.DataFrame([x_values], columns=FEATURE_COLUMNS)

            raw_predicted_price = float(
                self.model.predict(X)[0]
            )

            if not np.isfinite(raw_predicted_price):
                logger.warning(
                    "Model produced non-finite prediction for product_id=%s",
                    product_id,
                )
                return self._finalize_response(
                    PredictionResponse(
                        schema_version=SCHEMA_VERSION,
                        status=PredictionStatus.ERROR,
                        product_id=product_id,
                        data_points_used=unique_count,
                        message="Model produced an invalid non-finite price prediction.",
                    ),
                    start_time,
                )

            predicted_price = round(
                raw_predicted_price,
                2,
            )

            if predicted_price <= 0:
                logger.warning(
                    "Model produced non-positive prediction for product_id=%s raw_value=%.4f",
                    product_id,
                    raw_predicted_price,
                )
                return self._finalize_response(
                    PredictionResponse(
                        schema_version=SCHEMA_VERSION,
                        status=PredictionStatus.ERROR,
                        product_id=product_id,
                        data_points_used=unique_count,
                        message=(
                            "Model produced a non-positive predicted price; "
                            "prediction cannot be returned."
                        ),
                    ),
                    start_time,
                )

            lower_bound, upper_bound, prediction_spread = (
                self._compute_prediction_uncertainty(X, predicted_price)
            )
            confidence_level = self._assess_confidence(
                predicted_price=predicted_price,
                prediction_spread=prediction_spread,
                unique_points_count=unique_count,
            )

            predicted_change = round(
                predicted_price - current_price,
                2,
            )

            predicted_change_percent = round(
                (predicted_change / current_price) * 100,
                2,
            )

            threshold = BUY_WAIT_THRESHOLD_PCT

            if predicted_change_percent < -threshold:

                recommendation = Recommendation.WAIT

                reason = (
                    f"The model predicts that the price may "
                    f"decrease by "
                    f"{abs(predicted_change_percent):.2f}% "
                    f"by the next day. Waiting may result in "
                    f"a lower price."
                )

            elif predicted_change_percent > threshold:

                recommendation = Recommendation.BUY_NOW

                reason = (
                    f"The model predicts that the price may "
                    f"increase by "
                    f"{predicted_change_percent:.2f}% "
                    f"by the next day. Buying now may avoid "
                    f"the expected increase."
                )

            else:

                recommendation = Recommendation.HOLD

                reason = (
                    "The predicted price is relatively close "
                    "to the current price, so no significant "
                    "price movement is expected by the next day."
                )

            consolidation_note = (
                f"Duplicate dates detected: consolidated {dup_count} duplicate-date observation(s) "
                "using the latest price per date."
                if dup_count > 0
                else None
            )

            return self._finalize_response(
                PredictionResponse(
                    schema_version=SCHEMA_VERSION,
                    status=PredictionStatus.SUCCESS,
                    product_id=product_id,
                    current_price=round(
                        current_price,
                        2,
                    ),
                    predicted_price=predicted_price,
                    predicted_change=predicted_change,
                    predicted_change_percent=predicted_change_percent,
                    recommendation=recommendation,
                    recommendation_reason=reason,
                    prediction_lower_bound=lower_bound,
                    prediction_upper_bound=upper_bound,
                    prediction_spread=prediction_spread,
                    confidence_level=confidence_level,
                    limitations=list(MODEL_LIMITATIONS),
                    model_name=self.model_name,
                    model_version=self.model_version,
                    data_points_used=unique_count,
                    message=consolidation_note,
                ),
                start_time,
            )

        except Exception:
            logger.exception(
                "Unexpected inference error for product_id=%s",
                product_id,
            )
            return self._finalize_response(
                PredictionResponse(
                    schema_version=SCHEMA_VERSION,
                    status=PredictionStatus.ERROR,
                    product_id=product_id,
                    message="Prediction failed due to an internal error.",
                ),
                start_time,
            )
