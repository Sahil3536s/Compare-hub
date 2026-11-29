"""
CompareHub ML Module - Review 2 Model Persistence
Author: Pranav

Saves the selected trained model (selected based on lower chronological test MAE)
using joblib along with feature metadata.

Verifies:
1. Model is saved to models/price_prediction_model.joblib
2. The saved model can be reloaded via joblib.load()
3. The reloaded model produces valid inference on sample feature input.
"""

import json
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, Any
import joblib
import numpy as np
import pandas as pd

from evaluate_models import evaluate_both_models
from train_models import FEATURE_COLUMNS, TARGET_COLUMN


def save_and_verify_model(
    model_output_path: str = "models/price_prediction_model.joblib",
    metadata_output_path: str = "models/price_prediction_metadata.json",
    dataset_path: str = "data/featured_training_dataset.csv",
) -> Dict[str, Any]:
    """Train, evaluate, select best model, save to disk, and verify inference upon reloading."""
    print("Running training and evaluation for model selection...")
    eval_results = evaluate_both_models(dataset_path)

    selected_name = eval_results["selected_model_name"]
    selected_model = eval_results["selected_model_obj"]
    selection_reason = eval_results["selection_reason"]
    best_metrics = eval_results["rf_metrics"] if selected_name == "Random Forest Regressor" else eval_results["lr_metrics"]

    # 1. Ensure models/ directory exists
    model_path = Path(model_output_path)
    metadata_path = Path(metadata_output_path)
    model_path.parent.mkdir(parents=True, exist_ok=True)

    # 2. Persist model using joblib
    joblib.dump(selected_model, model_path)
    print(f"\n[PERSISTENCE] Successfully saved trained model to: {model_path.resolve()}")

    # 3. Persist feature and training metadata
    metadata = {
        "selected_model": selected_name,
        "saved_model_path": str(model_path),
        "target_variable": TARGET_COLUMN,
        "prediction_horizon_days": 7,
        "features": FEATURE_COLUMNS,
        "feature_count": len(FEATURE_COLUMNS),
        "evaluation_metrics": {
            "test_mae": best_metrics["mae"],
            "test_rmse": best_metrics["rmse"],
            "test_r2": best_metrics["r2"],
        },
        "all_models_evaluated": {
            "LinearRegression": eval_results["lr_metrics"],
            "RandomForestRegressor": eval_results["rf_metrics"],
        },
        "selection_reason": selection_reason,
        "timestamp_utc": datetime.now(timezone.utc).isoformat(),
    }

    with open(metadata_path, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)
    print(f"[METADATA] Successfully saved model metadata to: {metadata_path.resolve()}")

    # 4. Verify model reload capability
    print("\n[VERIFICATION] Reloading model from disk via joblib.load()...")
    loaded_model = joblib.load(model_path)
    print("  -> Reload status: SUCCESS")

    # 5. Verify prediction on sample test input
    sample_features = np.array([[121595.40, 120500.00, 121000.00, 1095.40, 0.909, 0, 9]])
    sample_df = pd.DataFrame(sample_features, columns=FEATURE_COLUMNS)
    test_pred = float(loaded_model.predict(sample_features)[0])

    print("\n[INFERENCE TEST ON LOADED ARTIFACT]")
    print(f"  Input Features:     {sample_df.to_dict(orient='records')[0]}")
    print(f"  Predicted Future Price (7-Day): INR {test_pred:,.2f}")

    # Summary
    print("\n" + "=" * 65)
    print("CompareHub ML Model Persistence Summary")
    print("=" * 65)
    print(f"Selected Model:       {selected_name}")
    print(f"Model File Path:      {model_path.resolve()}")
    print(f"Metadata File Path:   {metadata_path.resolve()}")
    print(f"File Size:            {model_path.stat().st_size / 1024:.2f} KB")
    print(f"Reload Verified:      YES (Loaded and tested successfully)")
    print(f"Sample Prediction:    INR {test_pred:,.2f}")
    print("=" * 65)

    return {
        "model_path": str(model_path.resolve()),
        "metadata_path": str(metadata_path.resolve()),
        "selected_model": selected_name,
        "sample_prediction": test_pred,
    }


if __name__ == "__main__":
    save_and_verify_model()
