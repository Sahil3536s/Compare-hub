"""
CompareHub ML Module - Review 2 Visualization
Author: Pranav

Generates the Actual vs. Predicted Price comparison plot on the held-out test dataset
using the selected trained model (Random Forest Regressor).

Saves graph to:
- ml-service/graphs/actual_vs_predicted.png
"""

from pathlib import Path
import matplotlib.pyplot as plt
import pandas as pd
import numpy as np

from evaluate_models import evaluate_both_models


def plot_actual_vs_predicted(
    output_png: str = "graphs/actual_vs_predicted.png",
    dataset_path: str = "data/featured_training_dataset.csv"
) -> str:
    """Generate and save the Actual vs Predicted Price chart on test data."""
    # Obtain genuine evaluation data and predictions
    eval_data = evaluate_both_models(dataset_path)

    test_df = eval_data["test_df"].copy()
    y_test = eval_data["y_test"]
    rf_preds = eval_data["rf_preds"]
    selected_name = eval_data["selected_model_name"]
    mae = eval_data["rf_metrics"]["mae"]
    rmse = eval_data["rf_metrics"]["rmse"]
    r2 = eval_data["rf_metrics"]["r2"]

    test_df["actual_price"] = y_test
    test_df["predicted_price"] = rf_preds

    # Ensure output directory exists
    out_path = Path(output_png)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    # Setup Plot Style & Figure
    fig, axes = plt.subplots(2, 1, figsize=(14, 10), gridspec_kw={"height_ratios": [2.5, 1.5]})

    # --- Subplot 1: Chronological Test Time Series for Representative Products ---
    ax1 = axes[0]
    
    # Select 2 distinct representative products for clear time-series visualization
    sample_pids = [1, 2]  # iPhone 15 Pro and Galaxy S24 Ultra
    colors_actual = ["#1f77b4", "#2ca02c"]
    colors_pred = ["#ff7f0e", "#d62728"]

    for idx, pid in enumerate(sample_pids):
        prod_data = test_df[test_df["product_id"] == pid].sort_values("date")
        pname = prod_data["product_name"].iloc[0] if len(prod_data) > 0 else f"Product {pid}"
        
        ax1.plot(
            prod_data["date"],
            prod_data["actual_price"],
            label=f"Actual Price ({pname})",
            color=colors_actual[idx],
            linewidth=2.2,
            marker="o",
            markersize=4,
        )
        ax1.plot(
            prod_data["date"],
            prod_data["predicted_price"],
            label=f"Predicted Price ({pname} - {selected_name})",
            color=colors_pred[idx],
            linewidth=2.0,
            linestyle="--",
            marker="x",
            markersize=5,
        )

    ax1.set_title(
        f"CompareHub ML Review 2: Actual vs Predicted Price (7-Day Forecast)\n"
        f"Model: {selected_name} | Test MAE: INR {mae:.2f} | Test RMSE: INR {rmse:.2f} | R²: {r2:.4f}",
        fontsize=13,
        fontweight="bold",
        pad=12,
    )
    ax1.set_xlabel("Test Timeline / Date", fontsize=11, fontweight="semibold")
    ax1.set_ylabel("Price (INR)", fontsize=11, fontweight="semibold")
    ax1.grid(True, linestyle=":", alpha=0.6)
    ax1.legend(loc="upper right", frameon=True, fontsize=9)
    ax1.tick_params(axis="x", rotation=45)

    # --- Subplot 2: Actual vs. Predicted Parity / Scatter Across All Test Samples ---
    ax2 = axes[1]
    ax2.scatter(
        test_df["actual_price"],
        test_df["predicted_price"],
        color="#4b0082",
        alpha=0.65,
        edgecolors="k",
        s=35,
        label=f"All Test Observations (N = {len(test_df)})",
    )
    
    # 45-degree ideal fit line
    min_val = min(test_df["actual_price"].min(), test_df["predicted_price"].min())
    max_val = max(test_df["actual_price"].max(), test_df["predicted_price"].max())
    ax2.plot([min_val, max_val], [min_val, max_val], color="crimson", linestyle="--", linewidth=1.8, label="Ideal Parity Line (y = x)")

    ax2.set_title("Test Set Price Correlation (Actual vs Predicted)", fontsize=11, fontweight="bold")
    ax2.set_xlabel("Actual Future Price (INR)", fontsize=10, fontweight="semibold")
    ax2.set_ylabel("Predicted Future Price (INR)", fontsize=10, fontweight="semibold")
    ax2.grid(True, linestyle=":", alpha=0.6)
    ax2.legend(loc="upper left", frameon=True, fontsize=9)

    plt.tight_layout()
    plt.savefig(out_path, dpi=300, bbox_inches="tight")
    plt.close()

    print("\n" + "=" * 60)
    print(f"Graph generated and saved successfully!")
    print(f"Location:  {out_path.resolve()}")
    print(f"File Size: {out_path.stat().st_size / 1024:.2f} KB")
    print(f"Exists:    {out_path.exists()}")
    print("=" * 60)

    return str(out_path.resolve())


if __name__ == "__main__":
    plot_actual_vs_predicted()
