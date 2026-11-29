"""
Feature engineering for price prediction.

All features are computed strictly from past observations to prevent data leakage.
Features are built on a daily-resampled price series (using the last observed price per day).
"""

import numpy as np
import pandas as pd
from typing import List, Dict, Any

# Ordered list of feature columns used for model training and inference.
# IMPORTANT: this order must remain stable between training and prediction.
FEATURE_COLUMNS = [
    "current_price",
    "previous_price",
    "7_day_average",
    "price_change",
    "price_change_percent",
    "day_of_week",
    "month",
]


def build_features_from_price_points(
    price_points: List[Dict[str, Any]]
) -> pd.DataFrame:
    """
    Convert a list of {date, price} dicts into a feature DataFrame with exactly
    the 7 features required by the trained model (plus 30d rolling stats for deal quality).

    Steps:
      1. Parse dates and prices.
      2. Remove invalid/negative prices.
      3. Sort chronologically.
      4. Resample to daily frequency (last price per day, forward-fill gaps).
      5. Compute 7 features strictly from past observations (no future leakage):
         - current_price: Price at observation time t
         - previous_price: Price at observation time t-1 (falls back to current_price for day 0)
         - 7_day_average: Rolling 7-day mean of current_price [t-6 to t]
         - price_change: current_price - previous_price
         - price_change_percent: ((current_price - previous_price) / previous_price) * 100.0
         - day_of_week: 0=Monday ... 6=Sunday
         - month: 1=Jan ... 12=Dec
      6. Compute rolling 30d statistics (avg_price_30d, min_price_30d) for deal quality.
      7. Return a DataFrame indexed by date with FEATURE_COLUMNS available.

    Args:
        price_points: List of dicts with at least {"date": str, "price": float}.

    Returns:
        DataFrame with one row per day and columns in FEATURE_COLUMNS, plus a
        'date' column.
    """
    if not price_points:
        return pd.DataFrame()

    df = pd.DataFrame(price_points)
    if "date" not in df.columns or "price" not in df.columns:
        return pd.DataFrame()

    df["date"] = pd.to_datetime(df["date"], errors="coerce")
    df["price"] = pd.to_numeric(df["price"], errors="coerce")

    # Data cleaning
    df = df.dropna(subset=["date", "price"])
    df = df[df["price"] > 0]

    if df.empty:
        return pd.DataFrame()

    df = df.sort_values("date").reset_index(drop=True)
    df = df.set_index("date")

    # Resample to daily — last recorded price per day, forward-fill missing days
    price_series = df["price"].resample("D").last().ffill()

    if price_series.empty:
        return pd.DataFrame()

    result = pd.DataFrame(index=price_series.index)
    result["current_price"] = price_series.round(2)

    # 1. previous_price: Price at observation time t-1 (fallback to current_price)
    result["previous_price"] = result["current_price"].shift(1).fillna(result["current_price"]).round(2)

    # 2. 7_day_average: Rolling mean of past 7 days up to day t
    result["7_day_average"] = result["current_price"].rolling(7, min_periods=1).mean().round(2)

    # 3. price_change: Absolute price difference from previous price
    result["price_change"] = (result["current_price"] - result["previous_price"]).round(2)

    # 4. price_change_percent: Relative percentage change from previous price
    prev_p = result["previous_price"].values
    curr_p = result["current_price"].values
    pct = np.where(prev_p > 0, ((curr_p - prev_p) / prev_p) * 100.0, 0.0)
    result["price_change_percent"] = np.round(pct, 4)

    # 5. Calendar context features (cyclical time indicators)
    result["day_of_week"] = result.index.dayofweek.astype(float)
    result["month"] = result.index.month.astype(float)

    # Rolling 30d stats used by predictor for statistical deal quality
    result["avg_price_30d"] = result["current_price"].rolling(30, min_periods=1).mean().round(2)
    result["min_price_30d"] = result["current_price"].rolling(30, min_periods=1).min().round(2)

    result = result.reset_index().rename(columns={"index": "date", "date": "date"})

    # Ensure all expected feature columns exist (fill missing with 0.0)
    for col in FEATURE_COLUMNS:
        if col not in result.columns:
            result[col] = 0.0

    return result


def build_training_dataset(
    price_records: List[Dict[str, Any]], prediction_horizon_days: int = 7
) -> pd.DataFrame:
    """
    Build a supervised learning dataset from raw price records.

    Each row represents a feature snapshot at time T, with the target
    being the actual price at time T + prediction_horizon_days.

    Args:
        price_records: List of dicts with {"date", "price", "product_id"}.
        prediction_horizon_days: Number of days ahead to predict (default 7).

    Returns:
        DataFrame with FEATURE_COLUMNS + "future_price_7d" target column.
        Rows are in chronological order (no shuffling).
    """
    if not price_records:
        return pd.DataFrame()

    df_all = pd.DataFrame(price_records)
    df_all["date"] = pd.to_datetime(df_all["date"], errors="coerce")
    df_all["price"] = pd.to_numeric(df_all["price"], errors="coerce")
    df_all = df_all.dropna(subset=["date", "price"])
    df_all = df_all[df_all["price"] > 0]

    all_rows = []

    for product_id, group in df_all.groupby("product_id"):
        group = group.sort_values("date")
        points = group[["date", "price"]].to_dict("records")
        points = [{"date": str(r["date"].date()), "price": float(r["price"])} for r in points]

        feature_df = build_features_from_price_points(points)
        if feature_df.empty:
            continue

        feature_df["product_id"] = product_id
        feature_df["date"] = pd.to_datetime(feature_df["date"])

        # Create target: price 7 days in the future
        daily_price = feature_df.set_index("date")["current_price"]
        future_prices = daily_price.shift(-prediction_horizon_days)
        feature_df = feature_df.set_index("date")
        feature_df["future_price_7d"] = future_prices
        feature_df = feature_df.reset_index()

        # Drop rows without a valid future target (the last 7 days have no future price)
        feature_df = feature_df.dropna(subset=["future_price_7d"])
        all_rows.append(feature_df)

    if not all_rows:
        return pd.DataFrame()

    dataset = pd.concat(all_rows, ignore_index=True)
    dataset = dataset.sort_values("date").reset_index(drop=True)
    return dataset
