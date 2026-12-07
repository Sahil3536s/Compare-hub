"""
Integration tests for the FastAPI ML service endpoints.
"""

import logging
import sys
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).parent.parent))


def make_price_points(n: int = 25, base_price: float = 58000.0):
    today = datetime.now(timezone.utc).date()
    return [
        {"date": str(today - timedelta(days=n - 1 - i)), "price": base_price + i * 50.0}
        for i in range(n)
    ]


@pytest.fixture(scope="module")
def client():
    from app.main import app
    return TestClient(app)


class TestHealthEndpoint:
    def test_health_returns_up_when_model_loaded(self, client):
        response = client.get("/health")
        assert response.status_code == 200
        data = response.json()
        assert data["status"] == "UP"
        assert data["model_loaded"] is True
        assert data["model_name"] is not None
        assert data["model_version"] == "1.0"

    def test_health_returns_degraded_when_model_unavailable(self, client):
        import app.main as main_module

        with patch.object(main_module.predictor, "is_loaded", return_value=False):
            response = client.get("/health")
            assert response.status_code == 200
            data = response.json()
            assert data["status"] == "DEGRADED"
            assert data["model_loaded"] is False
            assert data["model_name"] is None
            assert data["model_version"] is None

            info_response = client.get("/model-info")
            assert info_response.status_code == 503


class TestPredictPriceEndpoint:
    def test_insufficient_data_returns_correct_status(self, client):
        payload = {
            "product_id": 1,
            "price_points": [{"date": "2024-01-01", "price": 50000.0}],
        }
        response = client.post("/predict-price", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["status"] == "INSUFFICIENT_DATA"
        assert data["predicted_price"] is None

    def test_model_not_loaded_when_no_model_file(self, client, monkeypatch):
        import app.main as main_module

        monkeypatch.setattr(main_module.predictor, "model", None)
        monkeypatch.setattr(
            main_module.predictor,
            "model_load_error",
            "Configured model artifact was not found.",
        )

        payload = {
            "product_id": 2,
            "price_points": make_price_points(n=25),
        }
        response = client.post("/predict-price", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "MODEL_NOT_LOADED"
        assert data["predicted_price"] is None
        assert data["predicted_price_7d"] is None
        assert data["recommendation"] is None
        assert data["prediction_lower_bound"] is None
        assert data["prediction_upper_bound"] is None
        assert data["prediction_spread"] is None
        assert data["confidence_level"] is None
        assert data["limitations"] is None
        assert "could not be loaded" in data["message"].lower()

    def test_invalid_price_rejected_by_schema(self, client):
        payload = {
            "product_id": 3,
            "price_points": [{"date": "2024-01-01", "price": -100.0}],
        }
        response = client.post("/predict-price", json=payload)
        # Pydantic validation should reject negative prices with 422
        assert response.status_code == 422

    def test_missing_product_id_rejected(self, client):
        payload = {"price_points": make_price_points(n=5)}
        response = client.post("/predict-price", json=payload)
        assert response.status_code == 422

    def test_response_structure_for_insufficient_data(self, client):
        payload = {
            "product_id": 99,
            "price_points": make_price_points(n=5),
        }
        response = client.post("/predict-price", json=payload)
        data = response.json()
        assert "status" in data
        assert "message" in data
        assert data["schema_version"] == "1.0"
        assert data["predicted_price"] is None
        assert data["recommendation"] is None


class TestCanonicalPredictEndpoint:
    def test_predict_backward_compatible_without_schema_version(self, client):
        payload = {
            "product_id": 10,
            "price_points": make_price_points(n=25, base_price=58000.0),
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "SUCCESS"
        assert data["product_id"] == 10
        assert data["predicted_price"] is not None
        assert data["recommendation"] in ("BUY_NOW", "WAIT", "HOLD")
        assert data["data_points_used"] == 25

    def test_predict_accepts_explicit_schema_version_1_0(self, client):
        payload = {
            "schema_version": "1.0",
            "product_id": 11,
            "price_points": make_price_points(n=25, base_price=60000.0),
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "SUCCESS"

    def test_predict_rejects_unsupported_schema_version(self, client):
        payload = {
            "schema_version": "2.0",
            "product_id": 12,
            "price_points": make_price_points(n=25),
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 422

    def test_predict_insufficient_data_includes_schema_version(self, client):
        payload = {
            "product_id": 13,
            "price_points": make_price_points(n=5),
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "INSUFFICIENT_DATA"
        assert data["predicted_price"] is None


class TestPredictInputValidationAndStaleHandling:
    """Comprehensive API tests for Step 3 validation and stale-history rules."""

    @pytest.mark.parametrize("bad_product_id", [0, -1, -999, True])
    def test_rejects_non_positive_or_bool_product_id(self, client, bad_product_id):
        payload = {
            "product_id": bad_product_id,
            "price_points": make_price_points(n=25),
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 422

    @pytest.mark.parametrize(
        "bad_date",
        ["01-12-2026", "2026/12/01", "20261201", "2026-02-30", "2026-13-01", "not-a-date", ""],
    )
    def test_rejects_malformed_dates_with_422(self, client, bad_date):
        payload = {
            "product_id": 1,
            "price_points": [{"date": bad_date, "price": 50000.0}],
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 422

    @pytest.mark.parametrize("bad_price", [0, 0.0, -10.5, "NaN", "inf", "-inf"])
    def test_rejects_zero_negative_nan_and_inf_prices(self, client, bad_price):
        today_utc = datetime.now(timezone.utc).date()
        payload = {
            "product_id": 1,
            "price_points": [{"date": str(today_utc), "price": bad_price}],
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 422

    def test_rejects_raw_json_nan_and_infinity(self, client):
        raw_body = '{"product_id": 1, "price_points": [{"date": "2026-12-01", "price": NaN}]}'
        response = client.post(
            "/predict",
            content=raw_body,
            headers={"Content-Type": "application/json"},
        )
        assert response.status_code == 422

        raw_inf = '{"product_id": 1, "price_points": [{"date": "2026-12-01", "price": Infinity}]}'
        response_inf = client.post(
            "/predict",
            content=raw_inf,
            headers={"Content-Type": "application/json"},
        )
        assert response_inf.status_code == 422

        raw_neg_inf = '{"product_id": 1, "price_points": [{"date": "2026-12-01", "price": -Infinity}]}'
        response_neg_inf = client.post(
            "/predict",
            content=raw_neg_inf,
            headers={"Content-Type": "application/json"},
        )
        assert response_neg_inf.status_code == 422

    def test_rejects_empty_price_points_list(self, client):
        payload = {"product_id": 1, "price_points": []}
        response = client.post("/predict", json=payload)
        assert response.status_code == 422

    def test_duplicate_dates_are_consolidated_for_spring_boot_payload(self, client):
        # Spring Boot can send multi-merchant points sharing calendar dates
        points = make_price_points(n=22, base_price=58000.0)
        latest_date = points[-1]["date"]
        points.append({"date": latest_date, "price": 59999.0, "merchant": "Flipkart"})
        payload = {
            "product_id": 42,
            "price_points": points,
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["status"] == "SUCCESS"
        assert data["schema_version"] == "1.0"
        assert data["data_points_used"] == 22
        assert data["current_price"] == 59999.0
        assert "duplicate" in data["message"].lower()

    def test_stale_history_returns_stale_data_without_prediction(self, client):
        old_end = datetime.now(timezone.utc).date() - timedelta(days=15)
        stale_points = [
            {"date": str(old_end - timedelta(days=24 - i)), "price": 58000.0 + i * 25.0}
            for i in range(25)
        ]
        payload = {
            "product_id": 55,
            "price_points": stale_points,
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "STALE_DATA"
        assert data["predicted_price"] is None
        assert data["recommendation"] is None
        assert data["data_points_used"] == 25
        assert "stale" in data["message"].lower()

    def test_future_dated_history_rejected_without_prediction(self, client):
        future_end = datetime.now(timezone.utc).date() + timedelta(days=1)
        future_points = [
            {"date": str(future_end - timedelta(days=24 - i)), "price": 58000.0 + i * 25.0}
            for i in range(25)
        ]
        response = client.post("/predict", json={"product_id": 56, "price_points": future_points})
        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "ERROR"
        assert data["predicted_price"] is None
        assert data["recommendation"] is None
        assert data["prediction_lower_bound"] is None
        assert data["prediction_upper_bound"] is None
        assert data["prediction_spread"] is None
        assert data["confidence_level"] is None
        assert data["limitations"] is None
        assert "future" in data["message"].lower()
        assert "utc" in data["message"].lower()

    def test_canonical_predict_returns_model_not_loaded_when_model_none(self, client, monkeypatch):
        import app.main as main_module

        monkeypatch.setattr(main_module.predictor, "model", None)
        monkeypatch.setattr(
            main_module.predictor,
            "model_load_error",
            "Configured model artifact was not found.",
        )

        health_res = client.get("/health")
        assert health_res.status_code == 200
        assert health_res.json()["status"] == "DEGRADED"
        assert health_res.json()["model_loaded"] is False

        info_res = client.get("/model-info")
        assert info_res.status_code == 503

        res = client.post(
            "/predict",
            json={"product_id": 57, "price_points": make_price_points(n=25)},
        )
        assert res.status_code == 200
        data = res.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "MODEL_NOT_LOADED"
        assert data["predicted_price"] is None
        assert data["recommendation"] is None
        assert data["confidence_level"] is None
        assert data["limitations"] is None
        assert "could not be loaded" in data["message"].lower()

    @pytest.mark.parametrize("bad_predicted_value", [0.0, -250.0, 0.001])
    def test_non_positive_model_prediction_returns_error_not_success(
        self, client, monkeypatch, bad_predicted_value
    ):
        import app.main as main_module

        mock_model = MagicMock()
        mock_model.predict.return_value = [bad_predicted_value]
        monkeypatch.setattr(main_module.predictor, "model", mock_model)

        res = client.post(
            "/predict",
            json={"product_id": 58, "price_points": make_price_points(n=25)},
        )
        assert res.status_code == 200
        data = res.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "ERROR"
        assert data["predicted_price"] is None
        assert data["recommendation"] is None
        assert data["prediction_lower_bound"] is None
        assert data["prediction_upper_bound"] is None
        assert data["prediction_spread"] is None
        assert data["confidence_level"] is None
        assert data["limitations"] is None
        assert "non-positive" in data["message"].lower()


class TestReliabilityErrorHandlingAndTiming:
    """Tests for Step 4 sanitized error responses, logging, timing, and timeout safeguards."""

    def test_validation_error_returns_structured_422_format(self, client, caplog):
        caplog.set_level(logging.WARNING, logger="comparehub.ml.api")
        response = client.post("/predict", json={"product_id": -5, "price_points": []})
        assert response.status_code == 422
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "ERROR"
        assert data["error"] == "VALIDATION_ERROR"
        assert "message" in data
        assert isinstance(data["detail"], list)
        assert any("validation failed" in rec.message.lower() for rec in caplog.records)

    def test_unhandled_exception_returns_sanitized_500_without_internals(self, caplog):
        from app.main import app

        caplog.set_level(logging.ERROR, logger="comparehub.ml.api")
        non_raising_client = TestClient(app, raise_server_exceptions=False)
        payload = {
            "product_id": 1,
            "price_points": make_price_points(n=25),
        }

        with patch("app.main.predictor.predict", side_effect=RuntimeError("/secret/internal/path failure")):
            response = non_raising_client.post("/predict", json=payload)

        assert response.status_code == 500
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "ERROR"
        assert data["error"] == "INTERNAL_SERVER_ERROR"
        assert "/secret/internal/path" not in response.text
        assert "RuntimeError" not in response.text
        assert "Traceback" not in response.text

    def test_predict_records_inference_duration_ms(self, client):
        payload = {
            "product_id": 101,
            "price_points": make_price_points(n=25),
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["status"] == "SUCCESS"
        assert isinstance(data["inference_duration_ms"], float)
        assert data["inference_duration_ms"] >= 0.0

    def test_inference_timeout_returns_safe_error_status(self, client, caplog):
        caplog.set_level(logging.ERROR, logger="comparehub.ml.api")
        payload = {
            "product_id": 102,
            "price_points": make_price_points(n=25),
        }

        def slow_predict(*args, **kwargs):
            time.sleep(0.15)
            raise AssertionError("Should have timed out before returning")

        with patch("app.main.INFERENCE_TIMEOUT_SECONDS", 0.02), patch(
            "app.main.predictor.predict", side_effect=slow_predict
        ):
            response = client.post("/predict", json=payload)

        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "ERROR"
        assert "timed out" in data["message"].lower()
        assert isinstance(data["inference_duration_ms"], float)
        assert any("timed out" in rec.message.lower() for rec in caplog.records)

    def test_canonical_predict_includes_uncertainty_confidence_and_limitations(self, client):
        payload = {
            "product_id": 201,
            "price_points": make_price_points(n=30, base_price=58000.0),
        }
        response = client.post("/predict", json=payload)
        assert response.status_code == 200
        data = response.json()
        assert data["schema_version"] == "1.0"
        assert data["status"] == "SUCCESS"
        assert data["prediction_lower_bound"] <= data["predicted_price"] <= data["prediction_upper_bound"]
        assert data["prediction_spread"] >= 0.0
        assert data["confidence_level"] in ("HIGH", "MEDIUM", "LOW")
        assert isinstance(data["limitations"], list) and len(data["limitations"]) >= 4
        assert data["recommendation"] in ("BUY_NOW", "WAIT", "HOLD")

    def test_non_success_api_responses_leave_uncertainty_null(self, client):
        old_end = datetime.now(timezone.utc).date() - timedelta(days=20)
        stale_points = [
            {"date": str(old_end - timedelta(days=24 - i)), "price": 58000.0}
            for i in range(25)
        ]
        stale_res = client.post("/predict", json={"product_id": 202, "price_points": stale_points})
        assert stale_res.status_code == 200
        stale_data = stale_res.json()
        assert stale_data["status"] == "STALE_DATA"
        assert stale_data["prediction_lower_bound"] is None
        assert stale_data["prediction_upper_bound"] is None
        assert stale_data["prediction_spread"] is None
        assert stale_data["confidence_level"] is None
        assert stale_data["limitations"] is None
