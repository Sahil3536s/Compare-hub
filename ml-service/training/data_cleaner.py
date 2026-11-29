"""
CompareHub ML Module - Review 2 Data Cleaner
Author: Pranav

Provides isolated data validation and cleaning functions for historical product price datasets.
Ensures:
1. Valid date formatting and time-series ordering.
2. Valid numeric, strictly positive price records.
3. Handling of missing or corrupt values (dropped).
4. Elimination of intra-day duplicate observations per product.
5. Removal of extreme anomaly price records (unrealistic price spikes/drops).
6. Strict chronological sorting to prevent data leakage in subsequent time-series modeling.
"""

from pathlib import Path
from typing import Optional, Tuple
import pandas as pd


def clean_price_history(
    df: pd.DataFrame,
    outlier_threshold_factor: float = 10.0
) -> Tuple[pd.DataFrame, dict]:
    """
    Clean raw product price history DataFrame.

    Returns:
        Tuple[pd.DataFrame, dict]: Cleaned chronological DataFrame and a summary of cleaning statistics.
    """
    stats = {
        "initial_rows": len(df),
        "missing_dropped": 0,
        "invalid_price_dropped": 0,
        "outliers_dropped": 0,
        "duplicates_dropped": 0,
        "final_rows": 0,
    }

    # Ensure required columns exist
    required_cols = {"date", "price"}
    product_identifier = "product_id" if "product_id" in df.columns else ("product_name" if "product_name" in df.columns else None)
    if not product_identifier:
        raise ValueError("Dataset must contain either 'product_id' or 'product_name' column.")
    
    required_cols.add(product_identifier)
    missing_cols = required_cols - set(df.columns)
    if missing_cols:
        raise ValueError(f"Missing required columns in dataset: {missing_cols}")

    # Step 1: Parse date and price values, coercing invalid entries to NaN
    df = df.copy()
    df["date"] = pd.to_datetime(df["date"], errors="coerce")
    df["price"] = pd.to_numeric(df["price"], errors="coerce")

    # Step 2: Remove missing dates or prices
    before_drop = len(df)
    df = df.dropna(subset=["date", "price", product_identifier])
    stats["missing_dropped"] = before_drop - len(df)

    # Step 3: Filter strictly positive valid prices (> 0)
    before_price = len(df)
    df = df[df["price"] > 0]
    stats["invalid_price_dropped"] = before_price - len(df)

    # Step 4: Remove unrealistic price outliers per product (spikes > 10x median or drops < 0.1x median)
    if len(df) > 0:
        before_outliers = len(df)
        medians = df.groupby(product_identifier)["price"].transform("median")
        valid_outlier_mask = (df["price"] >= medians * (1.0 / outlier_threshold_factor)) & (
            df["price"] <= medians * outlier_threshold_factor
        )
        df = df[valid_outlier_mask].copy()
        stats["outliers_dropped"] = before_outliers - len(df)

    # Step 5: Handle intra-day duplicates per product (keep latest observation per day per product/merchant)
    group_keys = [product_identifier, df["date"].dt.date]
    if "merchant" in df.columns:
        group_keys.append("merchant")
    
    before_dups = len(df)
    df = df.sort_values("date").groupby(group_keys, as_index=False).last()
    stats["duplicates_dropped"] = before_dups - len(df)

    # Step 6: Strict chronological sorting
    df = df.sort_values(["date", product_identifier]).reset_index(drop=True)
    stats["final_rows"] = len(df)

    return df, stats


def load_and_clean_dataset(
    input_path: str,
    output_path: Optional[str] = None
) -> Tuple[pd.DataFrame, dict]:
    """Load a raw CSV dataset, clean it, and optionally save the cleaned version."""
    path = Path(input_path)
    if not path.exists():
        raise FileNotFoundError(f"Input file not found: {input_path}")

    df_raw = pd.read_csv(path)
    df_clean, stats = clean_price_history(df_raw)

    if output_path:
        out_p = Path(output_path)
        out_p.parent.mkdir(parents=True, exist_ok=True)
        # Format date consistently as YYYY-MM-DD
        df_clean_to_save = df_clean.copy()
        df_clean_to_save["date"] = df_clean_to_save["date"].dt.strftime("%Y-%m-%d")
        df_clean_to_save.to_csv(out_p, index=False)

    return df_clean, stats
