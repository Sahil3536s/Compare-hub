"""
CompareHub ML Module - Review 2 Historical Dataset Generator
Author: Pranav

Generates a realistic sample historical product-price dataset for Review 2 ML development.
Spans 120 days across 12 representative products from popular electronics categories
and 3 major e-commerce platforms (Amazon, Flipkart, Croma).

DISCLAIMER / LABEL:
This dataset is SAMPLE / DEMO historical data designed specifically for offline ML model
development, time-series validation, and evaluation in Review 2.
"""

import csv
import random
from datetime import date, timedelta
from pathlib import Path
import pandas as pd

from data_cleaner import clean_price_history


PRODUCTS = [
    {"product_id": 1, "product_name": "Apple iPhone 15 Pro (128GB)", "base_price": 129900.0, "volatility": 0.02, "trend": -0.0003},
    {"product_id": 2, "product_name": "Samsung Galaxy S24 Ultra (256GB)", "base_price": 119999.0, "volatility": 0.025, "trend": -0.0004},
    {"product_id": 3, "product_name": "Apple MacBook Air M2 (256GB)", "base_price": 99900.0, "volatility": 0.018, "trend": -0.0002},
    {"product_id": 4, "product_name": "Sony WH-1000XM5 Wireless Headphones", "base_price": 29990.0, "volatility": 0.035, "trend": -0.0003},
    {"product_id": 5, "product_name": "Dell XPS 13 Laptop (16GB RAM, 512GB SSD)", "base_price": 114990.0, "volatility": 0.02, "trend": -0.0001},
    {"product_id": 6, "product_name": "Apple iPad Air 5th Gen (64GB WiFi)", "base_price": 54900.0, "volatility": 0.02, "trend": -0.0002},
    {"product_id": 7, "product_name": "OnePlus 12 5G (256GB)", "base_price": 64999.0, "volatility": 0.03, "trend": -0.0005},
    {"product_id": 8, "product_name": "Apple Watch Series 9 GPS (45mm)", "base_price": 41900.0, "volatility": 0.022, "trend": -0.0002},
    {"product_id": 9, "product_name": "Bose QuietComfort 45 Headphones", "base_price": 24900.0, "volatility": 0.03, "trend": -0.0002},
    {"product_id": 10, "product_name": "LG C3 55-inch 4K OLED Smart TV", "base_price": 119990.0, "volatility": 0.035, "trend": -0.0006},
    {"product_id": 11, "product_name": "Canon EOS R50 Mirrorless Camera", "base_price": 65990.0, "volatility": 0.025, "trend": -0.0001},
    {"product_id": 12, "product_name": "ASUS ROG Zephyrus G14 Gaming Laptop", "base_price": 139990.0, "volatility": 0.028, "trend": -0.0003},
]

MERCHANTS = ["Amazon", "Flipkart", "Croma"]


def generate_sample_historical_dataset(
    days: int = 120,
    output_path: str = "data/sample_product_price_history.csv",
    seed: int = 42,
) -> pd.DataFrame:
    """
    Generate chronological price points with realistic dynamics:
    - Base product price levels
    - Gradual price depreciation / drift over time
    - Weekly discount seasonality (slight weekend dips)
    - Monthly promotional sales cycles
    - Platform-specific pricing variance
    """
    random.seed(seed)
    # Chronological span ending on reference date
    end_date = date(2026, 9, 20)
    start_date = end_date - timedelta(days=days - 1)

    records = []

    for prod in PRODUCTS:
        pid = prod["product_id"]
        pname = prod["product_name"]
        base = prod["base_price"]
        volatility = prod["volatility"]
        trend = prod["trend"]

        curr_date = start_date
        while curr_date <= end_date:
            day_idx = (curr_date - start_date).days

            # Day-of-week seasonality (weekend sales)
            weekend_factor = -0.015 if curr_date.weekday() in (5, 6) else 0.0

            # 30-day promo sales cycle (festive/monthly sale discounts)
            promo_factor = -0.045 if (day_idx % 30) in (0, 1, 2) else 0.0

            # Random daily market shock (normal distribution)
            noise = random.gauss(0, volatility * 0.5)

            # Cumulative trend drift
            drift = trend * day_idx

            multiplier = 1.0 + drift + weekend_factor + promo_factor + noise
            # Bound multiplier between reasonable e-commerce bounds [0.75, 1.20]
            multiplier = max(0.75, min(1.20, multiplier))

            avg_daily_price = round(base * multiplier, 2)

            for merchant in MERCHANTS:
                merchant_diff = 1.0 + random.uniform(-0.015, 0.015)
                merchant_price = round(avg_daily_price * merchant_diff, 2)

                records.append({
                    "date": curr_date.strftime("%Y-%m-%d"),
                    "product_id": pid,
                    "product_name": pname,
                    "price": merchant_price,
                    "merchant": merchant,
                    "currency": "INR",
                })

            curr_date += timedelta(days=1)

    # Convert to DataFrame
    df_raw = pd.DataFrame(records)

    # Clean through validation pipeline
    df_clean, stats = clean_price_history(df_raw)

    out_file = Path(output_path)
    out_file.parent.mkdir(parents=True, exist_ok=True)
    df_clean.to_csv(out_file, index=False)

    print("=" * 60)
    print("CompareHub Historical Dataset Generation & Cleaning Summary")
    print("=" * 60)
    print(f"Output File:           {output_path}")
    print(f"Total Products:        {len(PRODUCTS)}")
    print(f"Date Range:            {start_date.strftime('%Y-%m-%d')} to {end_date.strftime('%Y-%m-%d')} ({days} days)")
    print(f"Total Records:         {len(df_clean)}")
    print(f"Columns:               {list(df_clean.columns)}")
    print(f"Cleaning Stats:        {stats}")
    print("=" * 60)

    return df_clean


if __name__ == "__main__":
    generate_sample_historical_dataset()
