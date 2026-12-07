# CompareHub ML Service

A FastAPI microservice providing **next-day (`t+1`) product price prediction** for CompareHub using genuine historical price data.

> **Important Model Disclaimer:**
> `pranav-ml/models/price_prediction_model.joblib` is currently loaded as a **temporary Review 2 development baseline** (`RandomForestRegressor`, `model_name`: `"Review 2 Price Prediction Model"`, `model_version`: `"1.0"`) pending confirmation of Dinesh's final Review 3 model artifact.

---

## Architecture & Spring Boot Integration

```text
React UI
  ↓
Spring Boot API (GET /api/products/{productId}/prediction)
  ↓  filters genuine history (isLive=true, dataSource="LIVE", provenance="VERIFIED_LIVE")
  ↓  POST ${ML_SERVICE_URL}/predict (schema_version="1.0")
FastAPI ML Service  ← THIS SERVICE
  ↓
RandomForestRegressor (.joblib baseline)
```

- Clients never call the FastAPI service directly in production flows; Spring Boot proxies requests through `MLServiceClient` with Resilience4j circuit-breaker fallback (`5s` connect timeout, `10s` read timeout).
- Spring Boot forwards schema version `"1.0"`, prediction bounds/spread, confidence level, limitations, inference duration, and explicit status values (`SUCCESS`, `INSUFFICIENT_DATA`, `STALE_DATA`, `MODEL_NOT_LOADED`, `ERROR`).

---

## Model & Feature Engineering

### Input Requirements
- Minimum **`20`** unique daily genuine price observations (`MIN_HISTORY_POINTS`, configurable).
- Latest observation must not be older than **`7` days** (`MAX_HISTORY_AGE_DAYS`, configurable).

### Feature Contract (Strict Order)
The loaded model must accept **`4`** features in this exact order (`feature_names_in_`):

| Order | Feature | Description |
|-------|---------|-------------|
| 1 | `current_price` | Most recent observed price (day `t`) |
| 2 | `previous_price` | Preceding observed daily price (day `t-1`) |
| 3 | `7_day_average` | 7-observation rolling mean (`min_periods=7`) |
| 4 | `price_change` | `current_price - previous_price` |

All features are computed strictly from past observations (no future leakage). Startup validation verifies `predict()`, `n_features_in_ == 4`, and exact `feature_names_in_` ordering.

### Recommendation Logic

| Condition | Recommendation |
|-----------|---------------|
| `predicted_change_percent < -BUY_WAIT_THRESHOLD_PCT` (default `-2.5%`) | `WAIT` |
| `predicted_change_percent > +BUY_WAIT_THRESHOLD_PCT` (default `+2.5%`) | `BUY_NOW` |
| Within `±BUY_WAIT_THRESHOLD_PCT` | `HOLD` |

---

## Confidence & Prediction Uncertainty

For `RandomForestRegressor` models exposing `estimators_`:
- **Tree Spread (`prediction_spread`)**: Standard deviation (`np.std`) across individual decision tree predictions, rounded to 2 decimal places.
- **Bounds (`prediction_lower_bound`, `prediction_upper_bound`)**: `[max(0.0, predicted_price - tree_std), max(lower_bound, predicted_price + tree_std)]`, rounded to 2 decimal places.
  - *Note:* These bounds reflect ensemble tree disagreement, **not** a statistically calibrated confidence interval or error guarantee.
- **Ordinal Confidence Level (`confidence_level`)** using relative spread `spread_pct = (prediction_spread / predicted_price) * 100` and unique daily observation count:
  - `HIGH`: `spread_pct <= 2.0%` **and** `unique_points_count >= 30`
  - `MEDIUM`: `spread_pct <= 5.0%` (including `<= 2.0%` when unique daily points `< 30`)
  - `LOW`: `spread_pct > 5.0%`
  - `null` when ensemble tree spread is unavailable (e.g., non-ensemble estimator).

---

## Model Limitations

Every `SUCCESS` response from `/predict` includes these explicit `limitations`:

1. Next-day (`t+1`) price estimator only; does not forecast multi-week or long-term price trajectories.
2. Relies exclusively on historical daily price features (`current_price`, `previous_price`, `7_day_average`, and `price_change`).
3. Does not account for flash sales, stockouts, sudden merchant changes, or external market events.
4. Prediction bounds and spread reflect Random Forest tree disagreement, not a statistically calibrated confidence interval or error guarantee.
5. Uses the temporary Review 2 baseline model pending confirmation of Dinesh's final Review 3 artifact.

---

## API Reference (Schema Version `1.0`)

Interactive documentation when running locally:
- **Swagger UI:** http://localhost:8000/docs
- **ReDoc:** http://localhost:8000/redoc

### `GET /health`
Reports service health and whether the configured model artifact loaded cleanly.

**Model loaded (`200 OK`):**
```json
{
  "status": "UP",
  "model_loaded": true,
  "model_name": "Review 2 Price Prediction Model",
  "model_version": "1.0"
}
```

**Model unavailable (`200 OK` — keeps container reachable while signaling degraded state):**
```json
{
  "status": "DEGRADED",
  "model_loaded": false,
  "model_name": null,
  "model_version": null
}
```

### `GET /model-info`
Returns loaded model metadata and expected feature contract (`200 OK`), or `503 Service Unavailable` (`{"detail": "Model not loaded."}`) if no valid model is loaded.

```json
{
  "model_name": "Review 2 Price Prediction Model",
  "version": "1.0",
  "prediction_horizon_days": 1,
  "feature_count": 4,
  "features": [
    "current_price",
    "previous_price",
    "7_day_average",
    "price_change"
  ]
}
```

### Canonical Endpoint: `POST /predict`

**Request (`schema_version` optional, defaults to `"1.0"`):**
```json
{
  "schema_version": "1.0",
  "product_id": 123,
  "price_points": [
    { "date": "2026-11-10", "price": 54000.0, "merchant": "Amazon" },
    { "date": "2026-11-11", "price": 54200.0, "merchant": "Flipkart" }
  ]
}
```

**Success Response (`200 OK`):**
```json
{
  "schema_version": "1.0",
  "status": "SUCCESS",
  "product_id": 123,
  "current_price": 54200.0,
  "predicted_price": 53950.25,
  "predicted_change": -249.75,
  "predicted_change_percent": -0.46,
  "recommendation": "HOLD",
  "recommendation_reason": "The predicted price is relatively close to the current price, so no significant price movement is expected by the next day.",
  "prediction_lower_bound": 53410.10,
  "prediction_upper_bound": 54490.40,
  "prediction_spread": 540.15,
  "confidence_level": "HIGH",
  "limitations": [
    "Next-day (t+1) price estimator only; does not forecast multi-week or long-term price trajectories.",
    "Relies exclusively on historical daily price features (current price, previous price, 7-day average, and 1-day price change).",
    "Does not account for flash sales, stockouts, sudden merchant changes, or external market events.",
    "Prediction bounds and spread reflect Random Forest tree disagreement, not a statistically calibrated confidence interval or error guarantee.",
    "Uses the temporary Review 2 baseline model pending confirmation of Dinesh's final Review 3 artifact."
  ],
  "model_name": "Review 2 Price Prediction Model",
  "model_version": "1.0",
  "data_points_used": 30,
  "inference_duration_ms": 12.45,
  "message": null
}
```

> **Legacy endpoint note:** `POST /predict-price` is retained solely as a deprecated backwards-compatibility wrapper (`predicted_price_7d`). Use `POST /predict` for all new integrations.

### Supported Prediction Statuses

| Status | Meaning | Notes |
|--------|---------|-------|
| `SUCCESS` | Prediction generated cleanly | Includes uncertainty bounds, spread, `confidence_level`, `limitations`, and `inference_duration_ms`. |
| `INSUFFICIENT_DATA` | Fewer than `MIN_HISTORY_POINTS` unique daily observations (or incomplete rolling features) | Uncertainty/prediction fields are `null`; `data_points_used` reflects deduplicated count. |
| `STALE_DATA` | Latest observation exceeds `MAX_HISTORY_AGE_DAYS` | Uncertainty/prediction fields are `null`; `message` reports age in days vs threshold. |
| `MODEL_NOT_LOADED` | Model artifact missing or failed contract check | `message` describes load failure without leaking host paths. |
| `ERROR` | Runtime failure, timeout (`INFERENCE_TIMEOUT_SECONDS`), future-dated history (`> current UTC date`), non-positive/non-finite model output, HTTP `422` validation failure, or HTTP `500` internal error | Structured sanitized error response; prediction/uncertainty fields remain `null`. |

### Input Validation Rules

- `schema_version`: Optional; if provided, must equal `"1.0"` (`422` otherwise).
- `product_id`: Must be a positive integer (`> 0`); booleans, zero, and negative values return HTTP `422`.
- `price_points`: Non-empty list required (`422` if empty).
- `date`: Strictly matches `YYYY-MM-DD` and valid calendar date (`422` for `DD-MM-YYYY`, `YYYY/MM/DD`, `2026-02-30`, etc.).
- `price`: Finite number strictly `> 0` (`422` for `0`, negative prices, `NaN`, `inf`, `-inf`).
- **Duplicate Dates:** Multiple entries on the same calendar date are sorted stably and consolidated (`keep="last"`), counted toward `MIN_HISTORY_POINTS` using unique dates, and noted in `message` on `SUCCESS`.
- **Future Date Rejection:** If the latest observation date is later than the current UTC date, `/predict` returns `status: "ERROR"` with `null` prediction/uncertainty fields.
- **Stale History Handling:** Age is measured as `(current_utc_date - latest_date).days`; history older than `MAX_HISTORY_AGE_DAYS` returns `STALE_DATA` with no forecast.
- **Structured Error Payloads:** HTTP `422` validation responses return `schema_version`, `status: "ERROR"`, `error: "VALIDATION_ERROR"`, `message`, and sanitized `detail`. Unhandled HTTP `500` errors return `status: "ERROR"`, `error: "INTERNAL_SERVER_ERROR"`, and a sanitized message without stack traces.

---

## Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `MIN_HISTORY_POINTS` | `20` | Minimum unique daily observations required for prediction. |
| `MAX_HISTORY_AGE_DAYS` | `7` | Maximum allowed age (in days) of the latest price observation. |
| `ML_SERVICE_HOST` | `0.0.0.0` | Bind host when running `python -m app.main`. |
| `ML_SERVICE_PORT` | `8000` | HTTP port when running `python -m app.main`. |
| `BUY_WAIT_THRESHOLD_PCT` | `2.5` | Percentage delta threshold separating `WAIT` / `HOLD` / `BUY_NOW`. |
| `INFERENCE_TIMEOUT_SECONDS` | `5.0` | Async timeout guard around `predictor.predict` execution. |
| `MODEL_PATH` | `<repo>/pranav-ml/models/price_prediction_model.joblib` | Path to the `.joblib` model artifact (`docker-compose.yml` and `Dockerfile` set `/app/pranav-ml/models/price_prediction_model.joblib`). |
| `METADATA_PATH` | `<repo>/pranav-ml/reports/model_metadata.json` | Optional metadata file path. |

---

## Setup & Startup Instructions

### 1. Local Development (Virtual Environment)

**Prerequisites:** Python 3.11+ (matches `python:3.11-slim` in `Dockerfile`).

**Windows (PowerShell):**
```powershell
cd ml-service
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

**macOS / Linux:**
```bash
cd ml-service
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

Verify locally:
```bash
curl http://localhost:8000/health
curl http://localhost:8000/model-info
```

### 2. Docker Compose (Recommended)

From the repository root:
```bash
docker compose up -d --build ml-service
```

`docker-compose.yml` mounts `./pranav-ml/models:/app/pranav-ml/models:ro` and sets `MODEL_PATH=/app/pranav-ml/models/price_prediction_model.joblib` with healthcheck `curl -f http://localhost:8000/health`.

**Standalone Docker build/run (from repository root):**
```bash
docker build -t comparehub-ml ./ml-service
docker run --rm -p 8000:8000 -v ./pranav-ml/models:/app/pranav-ml/models:ro comparehub-ml
```

### 3. Automated Tests

```bash
cd ml-service
python -m pytest tests/ -v
```

---

## Offline Model Training Reference (Baseline)

Training is strictly offline (`training/`). No HTTP retraining endpoint is exposed.

```bash
cd ml-service
python -m training.prepare_dataset --input data/price_history.csv --output data/training_dataset.csv
python -m training.train --dataset data/training_dataset.csv
```
