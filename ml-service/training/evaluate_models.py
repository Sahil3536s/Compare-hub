"""
CompareHub ML Module - Review 2 Model Evaluation
Author: Pranav

Evaluates the trained Linear Regression (Baseline) and Random Forest Regressor models
strictly on the held-out chronological test dataset.

Calculates:
- MAE (Mean Absolute Error)
- RMSE (Root Mean Squared Error)
- R² (Coefficient of Determination)

Ensures zero fabrication: all metrics are derived dynamically from actual test set predictions.
"""

import math
from pathlib import Path
from typing import Dict, Any
import numpy as np
import pandas as pd
from sklearn.metrics import mean_absolute_error, mean_squared_error, r2_score

from train_models import train_models


def compute_metrics(y_true: np.ndarray, y_pred: np.ndarray) -> Dict[str, float]:
    """Compute MAE, RMSE, and R2 dynamically from ground truth and predictions."""
    mae = mean_absolute_error(y_true, y_pred)
    rmse = math.sqrt(mean_squared_error(y_true, y_pred))
    r2 = r2_score(y_true, y_pred)
    return {
        "mae": float(mae),
        "rmse": float(rmse),
        "r2": float(r2),
    }


def evaluate_both_models(dataset_path: str = "data/featured_training_dataset.csv") -> Dict[str, Any]:
    """Train models and evaluate both on the held-out chronological test set."""
    train_results = train_models(dataset_path)

    X_test = train_results["data_splits"]["X_test"]
    y_test = train_results["data_splits"]["y_test"]
    test_df = train_results["data_splits"]["test_df"]

    lr_model = train_results["models"]["LinearRegression"]
    rf_model = train_results["models"]["RandomForestRegressor"]

    # Generate genuine predictions on held-out test data
    lr_preds = lr_model.predict(X_test)
    rf_preds = rf_model.predict(X_test)

    # Compute genuine metrics
    lr_metrics = compute_metrics(y_test, lr_preds)
    rf_metrics = compute_metrics(y_test, rf_preds)

    # Comparison Table
    print("\n" + "=" * 65)
    print("CHRONOLOGICAL TEST SET EVALUATION RESULTS (Actual Calculations)")
    print("=" * 65)
    print(f"{'Model':<25} {'MAE (INR)':>12} {'RMSE (INR)':>12} {'R² Score':>12}")
    print("-" * 65)
    print(f"{'Linear Regression':<25} {lr_metrics['mae']:>12.2f} {lr_metrics['rmse']:>12.2f} {lr_metrics['r2']:>12.4f}")
    print(f"{'Random Forest':<25} {rf_metrics['mae']:>12.2f} {rf_metrics['rmse']:>12.2f} {rf_metrics['r2']:>12.4f}")
    print("=" * 65)

    # Objective Model Selection based on Test MAE
    if lr_metrics["mae"] < rf_metrics["mae"]:
        selected_model_name = "Linear Regression"
        selected_model_obj = lr_model
        best_metrics = lr_metrics
        selection_reason = (
            f"Linear Regression achieved a lower MAE (INR {lr_metrics['mae']:.2f}) compared to "
            f"Random Forest (INR {rf_metrics['mae']:.2f}) on the chronological test split."
        )
    elif rf_metrics["mae"] < lr_metrics["mae"]:
        selected_model_name = "Random Forest Regressor"
        selected_model_obj = rf_model
        best_metrics = rf_metrics
        selection_reason = (
            f"Random Forest Regressor achieved a lower MAE (INR {rf_metrics['mae']:.2f}) compared to "
            f"Linear Regression (INR {lr_metrics['mae']:.2f}) on the chronological test split."
        )
    else:
        selected_model_name = "Linear Regression"
        selected_model_obj = lr_model
        best_metrics = lr_metrics
        selection_reason = "Both models achieved identical MAE; Linear Regression selected for simplicity."

    print(f"\n[SELECTED MODEL]: {selected_model_name}")
    print(f"Selection Basis:  {selection_reason}\n")

    return {
        "lr_metrics": lr_metrics,
        "rf_metrics": rf_metrics,
        "lr_preds": lr_preds,
        "rf_preds": rf_preds,
        "y_test": y_test,
        "test_df": test_df,
        "selected_model_name": selected_model_name,
        "selected_model_obj": selected_model_obj,
        "selection_reason": selection_reason,
    }


if __name__ == "__main__":
    evaluate_both_models()
