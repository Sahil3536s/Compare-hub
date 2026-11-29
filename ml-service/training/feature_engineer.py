"""
CompareHub ML Module - Review 2 Feature Engineering
Author: Pranav

Provides isolated feature extraction functions for historical product price data.
Strictly prevents data leakage by:
1. Sorting data strictly chronologically before computing any window or lag calculations.
2. Grouping by product_id so time-series calculations never bleed across different products.
3. Computing features using strictly past and current historical records (no lookahead / future info).
4. Generating the target variable (future_price_7d) separately for supervised learning without using it as an input feature.
"""

from pathlib import Path
from typing import List, Tuple
import pandas as pd
import numpy as np


# List of primary input feature columns used for Review 2 model training
FEATURE_COLUMNS = [
    "current_price",
    "previous_price",
    "7_day_average",
    "price_change",
    "price_change_percent",
    "day_of_week",
    "month",
]


def extract_features(
    df: pd.DataFrame,
    target_horizon_days: int = 7,
    drop_na_target: bool = True,
) -> pd.DataFrame:
    """
    Transform raw historical product price DataFrame into a feature-engineered DataFrame.

    Parameters:
        df (pd.DataFrame): Cleaned historical price dataframe with ['date', 'product_id', 'price', ...].
        target_horizon_days (int): Future horizon in days for supervised learning target (default: 7).
        drop_na_target (bool): If True, drops the final rows where future target is unknown.

    Returns:
        pd.DataFrame: Feature engineered DataFrame ready for model training/evaluation.
    """
    df = df.copy()
    df["date"] = pd.to_datetime(df["date"])

    # Aggregate to daily price per product (if multiple merchant feeds exist)
    if "merchant" in df.columns:
        # Group by date and product to get reliable daily product-level market price
        df_daily = (
            df.groupby(["product_id", "product_name", "date"], as_index=False)
            .agg({"price": "mean"})
            .sort_values(["product_id", "date"])
            .reset_index(drop=True)
        )
    else:
        df_daily = df.sort_values(["product_id", "date"]).reset_index(drop=True)

    engineered_frames = []

    # Process each product time-series independently to prevent cross-product leakage
    for (pid, pname), p_group in df_daily.groupby(["product_id", "product_name"]):
        p_df = p_group.sort_values("date").copy().reset_index(drop=True)

        # 1. current_price: Price at observation time t
        p_df["current_price"] = p_df["price"].round(2)

        # 2. previous_price: Price at observation time t-1 (strictly prior observation)
        p_df["previous_price"] = p_df["current_price"].shift(1)
        # Handle initial record where previous price is missing: fallback to current_price
        p_df["previous_price"] = p_df["previous_price"].fillna(p_df["current_price"]).round(2)

        # 3. 7_day_average: Rolling mean of past 7 days [t-6 to t] (strictly historical)
        p_df["7_day_average"] = (
            p_df["current_price"]
            .rolling(window=7, min_periods=1)
            .mean()
            .round(2)
        )

        # 4. price_change: Absolute price difference from previous price
        p_df["price_change"] = (p_df["current_price"] - p_df["previous_price"]).round(2)

        # 5. price_change_percent: Relative percentage change from previous price
        p_df["price_change_percent"] = (
            ((p_df["current_price"] - p_df["previous_price"]) / p_df["previous_price"]) * 100.0
        ).round(4)

        # 6. Calendar context features (cyclical time indicators)
        p_df["day_of_week"] = p_df["date"].dt.dayofweek  # 0 = Monday, 6 = Sunday
        p_df["month"] = p_df["date"].dt.month

        # 7. Supervised Learning Target: Future price 7 days ahead (t + 7)
        # Shift -7 looks into future price for label creation ONLY
        p_df["future_price_7d"] = p_df["current_price"].shift(-target_horizon_days).round(2)

        engineered_frames.append(p_df)

    dataset = pd.concat(engineered_frames, ignore_index=True)

    # Sort final dataset strictly chronologically by date
    dataset = dataset.sort_values(["date", "product_id"]).reset_index(drop=True)

    if drop_na_target:
        # Drop rows where future target is not available (last 7 days of dataset)
        dataset = dataset.dropna(subset=["future_price_7d"]).reset_index(drop=True)

    return dataset


def run_feature_pipeline(
    input_csv: str = "data/sample_product_price_history.csv",
    output_csv: str = "data/featured_training_dataset.csv",
) -> pd.DataFrame:
    """Read historical data, extract features, and save prepared dataset."""
    in_path = Path(input_csv)
    if not in_path.exists():
        raise FileNotFoundError(f"Input historical data not found at {input_csv}")

    df_raw = pd.read_csv(in_path)
    print(f"Loaded raw dataset from {input_csv} ({len(df_raw)} records)")

    featured_df = extract_features(df_raw, target_horizon_days=7, drop_na_target=True)

    out_path = Path(output_csv)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    featured_df.to_csv(out_path, index=False)

    print("=" * 60)
    print("Feature Engineering Pipeline Completed")
    print("=" * 60)
    print(f"Output Dataset:        {output_csv}")
    print(f"Total Rows:            {len(featured_df)}")
    print(f"Feature Columns:       {FEATURE_COLUMNS}")
    print(f"Target Column:         future_price_7d (7-day horizon)")
    print("=" * 60)

    return featured_df


if __name__ == "__main__":
    run_feature_pipeline()
