"""
CompareHub ML Module - Review 2 Model Training
Author: Pranav

Trains two regression models on chronological time-series price data:
1. Linear Regression (Baseline)
2. Random Forest Regressor (Comparison)

Strictly adheres to:
- Chronological 80/20 train/test split (zero random shuffling).
- No lookahead / data leakage: training set dates strictly precede test set dates.
- Reproducible random seed.
- Simple, explainable model configurations (no XGBoost, LSTM, or deep learning).
"""

from pathlib import Path
from typing import Tuple, Dict, Any
import numpy as np
import pandas as pd
from sklearn.linear_model import LinearRegression
from sklearn.ensemble import RandomForestRegressor
from sklearn.preprocessing import StandardScaler
from sklearn.pipeline import Pipeline


FEATURE_COLUMNS = [
    "current_price",
    "previous_price",
    "7_day_average",
    "price_change",
    "price_change_percent",
    "day_of_week",
    "month",
]

TARGET_COLUMN = "future_price_7d"


def chronological_split(
    df: pd.DataFrame,
    test_fraction: float = 0.20
) -> Tuple[pd.DataFrame, pd.DataFrame]:
    """
    Split time-series data chronologically based on date.
    Oldest 80% -> Train set.
    Newest 20% -> Test set.
    Zero shuffling is applied.
    """
    # Ensure strict chronological ordering
    df_sorted = df.sort_values("date").reset_index(drop=True)
    
    unique_dates = df_sorted["date"].unique()
    split_date_idx = int(len(unique_dates) * (1.0 - test_fraction))
    split_date = unique_dates[split_date_idx]

    train_df = df_sorted[df_sorted["date"] < split_date].copy().reset_index(drop=True)
    test_df = df_sorted[df_sorted["date"] >= split_date].copy().reset_index(drop=True)

    return train_df, test_df


def train_models(dataset_path: str = "data/featured_training_dataset.csv") -> Dict[str, Any]:
    """
    Load dataset, perform chronological split, and train both Linear Regression & Random Forest.
    """
    data_path = Path(dataset_path)
    if not data_path.exists():
        raise FileNotFoundError(f"Feature dataset not found at {dataset_path}")

    df = pd.read_csv(data_path)

    # Validate presence of features and target
    required_cols = set(FEATURE_COLUMNS) | {TARGET_COLUMN, "date"}
    missing = required_cols - set(df.columns)
    if missing:
        raise ValueError(f"Dataset missing required columns: {missing}")

    # Drop any remaining NaNs in features/target
    df = df.dropna(subset=FEATURE_COLUMNS + [TARGET_COLUMN]).reset_index(drop=True)

    # Perform chronological split
    train_df, test_df = chronological_split(df, test_fraction=0.20)

    train_dates = (str(train_df["date"].min())[:10], str(train_df["date"].max())[:10])
    test_dates = (str(test_df["date"].min())[:10], str(test_df["date"].max())[:10])

    X_train = train_df[FEATURE_COLUMNS].values
    y_train = train_df[TARGET_COLUMN].values

    X_test = test_df[FEATURE_COLUMNS].values
    y_test = test_df[TARGET_COLUMN].values

    # Model 1: Linear Regression (Baseline) with Standard Scaling
    print("Training Model 1: Linear Regression (Baseline)...")
    lr_pipeline = Pipeline([
        ("scaler", StandardScaler()),
        ("regressor", LinearRegression())
    ])
    lr_pipeline.fit(X_train, y_train)
    lr_status = "Successfully Trained"

    # Model 2: Random Forest Regressor (Comparison) with fixed random_state
    print("Training Model 2: Random Forest Regressor (Comparison)...")
    rf_model = RandomForestRegressor(
        n_estimators=100,
        max_depth=10,
        min_samples_split=5,
        min_samples_leaf=2,
        random_state=42,
        n_jobs=-1
    )
    rf_model.fit(X_train, y_train)
    rf_status = "Successfully Trained"

    results = {
        "train_rows": len(train_df),
        "test_rows": len(test_df),
        "feature_names": FEATURE_COLUMNS,
        "target_variable": TARGET_COLUMN,
        "train_date_range": f"{train_dates[0]} to {train_dates[1]}",
        "test_date_range": f"{test_dates[0]} to {test_dates[1]}",
        "lr_status": lr_status,
        "rf_status": rf_status,
        "models": {
            "LinearRegression": lr_pipeline,
            "RandomForestRegressor": rf_model,
        },
        "data_splits": {
            "train_df": train_df,
            "test_df": test_df,
            "X_train": X_train,
            "y_train": y_train,
            "X_test": X_test,
            "y_test": y_test,
        }
    }

    # Print summary output
    print("\n" + "=" * 60)
    print("CompareHub ML Model Training Summary")
    print("=" * 60)
    print(f"Training Rows:                  {results['train_rows']}")
    print(f"Testing Rows:                   {results['test_rows']}")
    print(f"Features:                       {results['feature_names']}")
    print(f"Target Variable:                {results['target_variable']}")
    print(f"Training Date Range:            {results['train_date_range']}")
    print(f"Testing Date Range:             {results['test_date_range']}")
    print(f"Linear Regression Status:       {results['lr_status']}")
    print(f"Random Forest Regressor Status: {results['rf_status']}")
    print("=" * 60)

    return results


if __name__ == "__main__":
    train_models()
