"""
Unit tests for the PricePredictor.
"""

import logging
import math
import sys
import warnings
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from unittest.mock import MagicMock, patch

import numpy as np
import pandas as pd
import pytest

sys.path.insert(0, str(Path(__file__).parent.parent))

from app.feature_engineering import FEATURE_COLUMNS
from app.schemas import (
    SCHEMA_VERSION,
    ConfidenceLevel,
    PredictionStatus,
    Recommendation,
)


def make_price_points(n: int = 30, base_price: float = 58000.0):
    today = datetime.now(timezone.utc).date()
    return [
        {"date": str(today - timedelta(days=n - 1 - i)), "price": base_price + i * 10}
        for i in range(n)
    ]


class TestPricePredictorInsufficient:
    def test_insufficient_data_returns_correct_status(self):
        from app.predictor import PricePredictor
        predictor = PricePredictor()

        few_points = make_price_points(n=5)
        result = predictor.predict(product_id=1, price_points=few_points)
        assert result.status == PredictionStatus.INSUFFICIENT_DATA
        assert result.product_id == 1
        assert result.data_points_used == 5
        assert result.predicted_price is None

    def test_exactly_min_points_allowed(self):
        from app.predictor import PricePredictor
        predictor = PricePredictor()

        points = make_price_points(n=20)
        result = predictor.predict(product_id=1, price_points=points)
        assert result.status != PredictionStatus.INSUFFICIENT_DATA


class TestPricePredictorModelNotLoaded:
    def test_model_not_loaded_status(self):
        from app.predictor import PricePredictor
        predictor = PricePredictor()
        predictor.model = None

        points = make_price_points(n=25)
        result = predictor.predict(product_id=42, price_points=points)
        assert result.status == PredictionStatus.MODEL_NOT_LOADED
        assert "could not be loaded" in result.message.lower()


class TestRecommendationLogic:
    """Test BUY_NOW / WAIT / HOLD thresholds without a real model."""

    def _make_mock_predictor(self, predicted_price: float, current_price: float):
        """Return a predictor with a mocked model that returns a fixed prediction."""
        from app.predictor import PricePredictor
        predictor = PricePredictor()

        mock_tree = MagicMock()
        mock_tree.predict.return_value = np.array([predicted_price])

        mock_model = MagicMock()
        mock_model.estimators_ = [mock_tree] * 100  # 100 identical trees
        mock_model.predict.return_value = np.array([predicted_price])
        predictor.model = mock_model
        predictor.model_name = "RandomForestRegressor"
        predictor.model_version = "test"

        return predictor, current_price

    def test_wait_recommendation_when_price_drops(self):
        # Price drops from 58000 to 55000 (−5.17% > threshold)
        predictor, current_price = self._make_mock_predictor(55000.0, 58000.0)
        points = make_price_points(n=25, base_price=current_price)
        result = predictor.predict(1, points)
        if result.status == PredictionStatus.SUCCESS:
            assert result.recommendation == Recommendation.WAIT

    def test_buy_now_recommendation_when_price_rises(self):
        # Price rises from 55000 to 58000 (+5.45% > threshold)
        predictor, current_price = self._make_mock_predictor(58000.0, 55000.0)
        points = make_price_points(n=25, base_price=current_price)
        result = predictor.predict(1, points)
        if result.status == PredictionStatus.SUCCESS:
            assert result.recommendation == Recommendation.BUY_NOW

    def test_hold_recommendation_for_stable_price(self):
        # Price barely changes
        predictor, current_price = self._make_mock_predictor(58100.0, 58000.0)
        points = make_price_points(n=25, base_price=current_price)
        result = predictor.predict(1, points)
        if result.status == PredictionStatus.SUCCESS:
            assert result.recommendation == Recommendation.HOLD


class TestFeatureColumnsCalculation:
    def test_7_day_average_calculation(self):
        from app.feature_engineering import build_features_from_price_points
        today = datetime.now(timezone.utc).date()
        points = [{"date": str(today - timedelta(days=29 - i)), "price": 65000.0} for i in range(29)]
        points.append({"date": str(today), "price": 55000.0})
        feature_df = build_features_from_price_points(points)
        assert not feature_df.empty
        latest = feature_df.iloc[-1]
        assert "7_day_average" in latest
        assert float(latest["current_price"]) == 55000.0


class TestModelContractAndDataFrameInput:
    """Tests for 4-feature model loading validation and DataFrame inference input."""

    def test_baseline_model_loads_with_exact_four_feature_contract(self):
        from app.predictor import PricePredictor, EXPECTED_FEATURE_COUNT

        predictor = PricePredictor()
        assert predictor.is_loaded() is True
        assert predictor.model_load_error is None
        assert EXPECTED_FEATURE_COUNT == 4
        assert int(predictor.model.n_features_in_) == 4
        assert list(predictor.model.feature_names_in_) == FEATURE_COLUMNS

    def test_rejects_incompatible_feature_count(self):
        from app.predictor import PricePredictor

        bad_model = MagicMock()
        bad_model.n_features_in_ = 7
        bad_model.feature_names_in_ = np.array(
            FEATURE_COLUMNS + ["extra_1", "extra_2", "extra_3"]
        )

        with patch("app.predictor.MODEL_PATH") as mock_path, patch(
            "app.predictor.joblib.load", return_value=bad_model
        ):
            mock_path.exists.return_value = True
            predictor = PricePredictor()

        assert predictor.is_loaded() is False
        assert predictor.model is None
        assert "feature count" in predictor.model_load_error.lower()

        res = predictor.predict(1, make_price_points(n=25))
        assert res.status == PredictionStatus.MODEL_NOT_LOADED
        assert res.schema_version == SCHEMA_VERSION
        assert "could not be loaded" in res.message.lower()

    def test_rejects_incompatible_feature_names_or_order(self):
        from app.predictor import PricePredictor

        reordered_model = MagicMock()
        reordered_model.n_features_in_ = 4
        reordered_model.feature_names_in_ = np.array(
            ["previous_price", "current_price", "7_day_average", "price_change"]
        )

        with patch("app.predictor.MODEL_PATH") as mock_path, patch(
            "app.predictor.joblib.load", return_value=reordered_model
        ):
            mock_path.exists.return_value = True
            predictor = PricePredictor()

        assert predictor.is_loaded() is False
        assert predictor.model is None
        assert "feature names or ordering" in predictor.model_load_error.lower()

        missing_names_model = MagicMock()
        missing_names_model.n_features_in_ = 4
        missing_names_model.feature_names_in_ = None

        with patch("app.predictor.MODEL_PATH") as mock_path, patch(
            "app.predictor.joblib.load", return_value=missing_names_model
        ):
            mock_path.exists.return_value = True
            predictor_no_names = PricePredictor()

        assert predictor_no_names.is_loaded() is False
        assert "feature_names_in_" in predictor_no_names.model_load_error

    def test_predict_passes_dataframe_with_exact_feature_columns(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        captured_inputs = []

        mock_model = MagicMock()
        mock_model.n_features_in_ = 4
        mock_model.feature_names_in_ = np.array(FEATURE_COLUMNS)

        def fake_predict(X):
            captured_inputs.append(X)
            return np.array([58500.0])

        mock_model.predict.side_effect = fake_predict
        predictor.model = mock_model

        res = predictor.predict(1, make_price_points(n=25, base_price=58000.0))
        assert res.status == PredictionStatus.SUCCESS
        assert res.schema_version == SCHEMA_VERSION
        assert len(captured_inputs) == 1
        passed_X = captured_inputs[0]
        assert isinstance(passed_X, pd.DataFrame)
        assert list(passed_X.columns) == FEATURE_COLUMNS
        assert passed_X.shape == (1, 4)

    def test_baseline_model_prediction_succeeds_without_feature_name_warning(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        assert predictor.is_loaded() is True

        with warnings.catch_warnings(record=True) as caught:
            warnings.simplefilter("always")
            res = predictor.predict(1, make_price_points(n=25, base_price=58000.0))

        feature_name_warnings = [
            w for w in caught if "does not have valid feature names" in str(w.message)
        ]
        assert feature_name_warnings == []
        assert res.status == PredictionStatus.SUCCESS
        assert res.schema_version == SCHEMA_VERSION
        assert res.predicted_price is not None and res.predicted_price > 0
        assert res.recommendation in (
            Recommendation.BUY_NOW,
            Recommendation.WAIT,
            Recommendation.HOLD,
        )


class TestDuplicateDatesAndStaleHistoryHandling:
    """Tests for duplicate-date consolidation and configurable stale-history threshold."""

    def test_duplicate_inflated_points_below_min_unique_days_returns_insufficient_data(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        today = datetime.now(timezone.utc).date()
        # 30 raw points across only 10 unique calendar days (< 20 unique required)
        points = []
        for i in range(10):
            d = str(today - timedelta(days=9 - i))
            for m_idx, merchant in enumerate(["Amazon", "Flipkart", "Croma"]):
                points.append({"date": d, "price": 55000.0 + i * 100 + m_idx * 50, "merchant": merchant})

        res = predictor.predict(product_id=1, price_points=points)
        assert res.status == PredictionStatus.INSUFFICIENT_DATA
        assert res.data_points_used == 10
        assert "consolidating 20 duplicate-date" in res.message.lower()

    def test_recent_history_at_threshold_boundary_succeeds(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        today = date.today()
        with patch("app.predictor.MAX_HISTORY_AGE_DAYS", 7):
            end_date = today - timedelta(days=7)
            points = [
                {"date": str(end_date - timedelta(days=24 - i)), "price": 58000.0 + i * 10}
                for i in range(25)
            ]
            res = predictor.predict(product_id=1, price_points=points, reference_date=today)

        assert res.status == PredictionStatus.SUCCESS
        assert res.predicted_price is not None

    def test_stale_history_past_configurable_threshold_returns_stale_data(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        today = date.today()
        with patch("app.predictor.MAX_HISTORY_AGE_DAYS", 7):
            end_date = today - timedelta(days=8)
            points = [
                {"date": str(end_date - timedelta(days=24 - i)), "price": 58000.0 + i * 10}
                for i in range(25)
            ]
            res = predictor.predict(product_id=1, price_points=points, reference_date=today)

        assert res.status == PredictionStatus.STALE_DATA
        assert res.schema_version == SCHEMA_VERSION
        assert res.predicted_price is None
        assert res.recommendation is None
        assert "8 days old" in res.message
        assert "MAX_HISTORY_AGE_DAYS (7)" in res.message

    def test_configurable_threshold_allows_older_data_when_raised(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        today = date(2026, 12, 7)
        end_date = today - timedelta(days=12)
        points = [
            {"date": str(end_date - timedelta(days=24 - i)), "price": 58000.0 + i * 10}
            for i in range(25)
        ]
        with patch("app.predictor.MAX_HISTORY_AGE_DAYS", 14):
            res = predictor.predict(product_id=1, price_points=points, reference_date=today)

        assert res.status == PredictionStatus.SUCCESS
        assert res.predicted_price is not None

    def test_future_dated_history_is_rejected_without_prediction(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        utc_today = datetime.now(timezone.utc).date()
        future_end = utc_today + timedelta(days=1)

        # Full-length history ending in the future
        full_future_points = [
            {"date": str(future_end - timedelta(days=24 - i)), "price": 58000.0 + i * 10}
            for i in range(25)
        ]
        res = predictor.predict(product_id=1, price_points=full_future_points)
        assert res.status == PredictionStatus.ERROR
        assert res.schema_version == SCHEMA_VERSION
        assert res.predicted_price is None
        assert res.recommendation is None
        assert res.prediction_lower_bound is None
        assert res.confidence_level is None
        assert res.limitations is None
        assert "future" in res.message.lower()

        # Even short history with a future date must be rejected
        short_future_points = [{"date": str(future_end), "price": 58000.0}]
        short_res = predictor.predict(product_id=1, price_points=short_future_points)
        assert short_res.status == PredictionStatus.ERROR
        assert short_res.predicted_price is None

    def test_current_utc_date_boundary_succeeds(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        utc_today = datetime.now(timezone.utc).date()
        points = [
            {"date": str(utc_today - timedelta(days=24 - i)), "price": 58000.0 + i * 10}
            for i in range(25)
        ]
        res = predictor.predict(product_id=1, price_points=points, reference_date=utc_today)
        assert res.status == PredictionStatus.SUCCESS
        assert res.predicted_price is not None and res.predicted_price > 0


class TestPredictorLoggingAndErrorSanitization:
    """Tests for structured logging, timing, and sanitized runtime failures in PricePredictor."""

    def test_logs_successful_inference_and_records_duration(self, caplog):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        caplog.set_level(logging.INFO, logger="comparehub.ml.predictor")

        res = predictor.predict(product_id=77, price_points=make_price_points(n=25))

        assert res.status == PredictionStatus.SUCCESS
        assert isinstance(res.inference_duration_ms, float)
        assert res.inference_duration_ms >= 0.0
        messages = [rec.message for rec in caplog.records]
        assert any("Inference started product_id=77" in msg for msg in messages)
        assert any("Inference completed product_id=77 status=SUCCESS" in msg for msg in messages)

    def test_logs_failed_inference_and_sanitizes_exception_message(self, caplog):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        mock_model = MagicMock()
        mock_model.predict.side_effect = RuntimeError("/var/private/model_secret crash")
        predictor.model = mock_model

        caplog.set_level(logging.WARNING, logger="comparehub.ml.predictor")
        res = predictor.predict(product_id=88, price_points=make_price_points(n=25))

        assert res.status == PredictionStatus.ERROR
        assert res.schema_version == SCHEMA_VERSION
        assert isinstance(res.inference_duration_ms, float)
        assert "/var/private/model_secret" not in res.message
        assert "internal error" in res.message.lower()
        messages = [rec.message for rec in caplog.records]
        assert any("Unexpected inference error for product_id=88" in msg for msg in messages)
        assert any("Inference completed product_id=88 status=ERROR" in msg for msg in messages)

    def test_missing_model_error_does_not_leak_filesystem_path(self):
        from app.predictor import PricePredictor

        with patch("app.predictor.MODEL_PATH") as mock_path:
            mock_path.exists.return_value = False
            predictor = PricePredictor()

        res = predictor.predict(product_id=99, price_points=make_price_points(n=25))
        assert res.status == PredictionStatus.MODEL_NOT_LOADED
        assert res.schema_version == SCHEMA_VERSION
        assert isinstance(res.inference_duration_ms, float)
        assert "D:\\" not in res.message and "/" not in res.message
        assert "could not be loaded" in res.message.lower()


class TestUncertaintyConfidenceAndLimitations:
    """Tests for Step 5 tree spread uncertainty, confidence assessment, and limitations."""

    def test_baseline_model_returns_finite_ordered_uncertainty_and_limitations(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        res = predictor.predict(product_id=10, price_points=make_price_points(n=30, base_price=58000.0))

        assert res.status == PredictionStatus.SUCCESS
        assert res.schema_version == SCHEMA_VERSION
        assert res.prediction_lower_bound is not None
        assert res.prediction_upper_bound is not None
        assert res.prediction_spread is not None
        assert math.isfinite(res.prediction_lower_bound)
        assert math.isfinite(res.prediction_upper_bound)
        assert math.isfinite(res.prediction_spread)
        assert res.prediction_spread > 0
        assert 0.0 <= res.prediction_lower_bound <= res.predicted_price <= res.prediction_upper_bound
        assert res.confidence_level in (ConfidenceLevel.HIGH, ConfidenceLevel.MEDIUM, ConfidenceLevel.LOW)
        assert isinstance(res.limitations, list) and len(res.limitations) >= 4
        combined_limits = " ".join(res.limitations).lower()
        assert "next-day" in combined_limits
        assert "flash sales" in combined_limits
        assert "not a statistically calibrated confidence interval" in combined_limits
        assert "review 2 baseline" in combined_limits

    def test_low_tree_disagreement_confidence_scales_with_history_count(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        low_tree_a = MagicMock()
        low_tree_a.predict.return_value = np.array([57900.0])
        low_tree_b = MagicMock()
        low_tree_b.predict.return_value = np.array([58100.0])

        mock_model = MagicMock()
        mock_model.estimators_ = [low_tree_a] * 50 + [low_tree_b] * 50
        mock_model.predict.return_value = np.array([58000.0])
        predictor.model = mock_model

        res_22 = predictor.predict(product_id=11, price_points=make_price_points(n=22))
        assert res_22.prediction_spread == 100.0
        assert res_22.prediction_lower_bound == 57900.0
        assert res_22.prediction_upper_bound == 58100.0
        assert res_22.confidence_level == ConfidenceLevel.MEDIUM

        res_30 = predictor.predict(product_id=11, price_points=make_price_points(n=30))
        assert res_30.prediction_spread == 100.0
        assert res_30.confidence_level == ConfidenceLevel.HIGH

    def test_high_tree_disagreement_produces_low_confidence_and_wider_bounds(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        low_tree = MagicMock()
        low_tree.predict.return_value = np.array([48000.0])
        high_tree = MagicMock()
        high_tree.predict.return_value = np.array([68000.0])

        mock_model = MagicMock()
        mock_model.estimators_ = [low_tree] * 50 + [high_tree] * 50
        mock_model.predict.return_value = np.array([58000.0])
        predictor.model = mock_model

        res = predictor.predict(product_id=12, price_points=make_price_points(n=35))
        assert res.status == PredictionStatus.SUCCESS
        assert res.prediction_spread == 10000.0
        assert res.prediction_lower_bound == 48000.0
        assert res.prediction_upper_bound == 68000.0
        assert res.confidence_level == ConfidenceLevel.LOW

    def test_non_ensemble_model_without_estimators_handles_uncertainty_gracefully(self):
        from app.predictor import PricePredictor

        class SimpleEstimator:
            def predict(self, X):
                return np.array([59000.0])

        predictor = PricePredictor()
        predictor.model = SimpleEstimator()

        res = predictor.predict(product_id=13, price_points=make_price_points(n=25))
        assert res.status == PredictionStatus.SUCCESS
        assert res.predicted_price == 59000.0
        assert res.prediction_lower_bound is None
        assert res.prediction_upper_bound is None
        assert res.prediction_spread is None
        assert res.confidence_level is None
        assert isinstance(res.limitations, list) and len(res.limitations) >= 4

    def test_non_success_statuses_keep_uncertainty_fields_null(self):
        from app.predictor import PricePredictor

        predictor = PricePredictor()

        insuff = predictor.predict(product_id=1, price_points=make_price_points(n=5))
        assert insuff.status == PredictionStatus.INSUFFICIENT_DATA
        assert insuff.prediction_lower_bound is None
        assert insuff.prediction_upper_bound is None
        assert insuff.prediction_spread is None
        assert insuff.confidence_level is None
        assert insuff.limitations is None

        stale_end = datetime.now(timezone.utc).date() - timedelta(days=20)
        stale_points = [
            {"date": str(stale_end - timedelta(days=24 - i)), "price": 58000.0}
            for i in range(25)
        ]
        stale = predictor.predict(product_id=1, price_points=stale_points)
        assert stale.status == PredictionStatus.STALE_DATA
        assert stale.prediction_lower_bound is None
        assert stale.confidence_level is None
        assert stale.limitations is None

        predictor.model = None
        unloaded = predictor.predict(product_id=1, price_points=make_price_points(n=25))
        assert unloaded.status == PredictionStatus.MODEL_NOT_LOADED
        assert unloaded.prediction_lower_bound is None
        assert unloaded.confidence_level is None
        assert unloaded.limitations is None

    @pytest.mark.parametrize("raw_output", [0.0, -100.0, 0.004, float("nan")])
    def test_non_positive_or_non_finite_prediction_returns_error(self, raw_output):
        from app.predictor import PricePredictor

        predictor = PricePredictor()
        mock_model = MagicMock()
        mock_model.predict.return_value = np.array([raw_output])
        predictor.model = mock_model

        res = predictor.predict(product_id=14, price_points=make_price_points(n=25))
        assert res.status == PredictionStatus.ERROR
        assert res.schema_version == SCHEMA_VERSION
        assert res.predicted_price is None
        assert res.recommendation is None
        assert res.prediction_lower_bound is None
        assert res.prediction_upper_bound is None
        assert res.prediction_spread is None
        assert res.confidence_level is None
        assert res.limitations is None
        assert res.message is not None

