# CompareHub Historical Product Price Dataset (Review 2)

**Author**: Pranav  
**Purpose**: Isolated Historical Price Dataset for ML Model Development and Evaluation  

---

## 📌 Dataset Nature and Source Notice

> **DATASET TYPE: SAMPLE / DEMO HISTORICAL DATA**  
> This dataset is synthetic/sample historical e-commerce price data generated to reflect real-world e-commerce price dynamics (weekly seasonality, periodic sales campaigns, trend drift, and multi-merchant variance).  
> It is specifically structured for offline ML feature engineering, model training, chronological evaluation, and comparison for Review 2.

---

## 📊 Dataset Overview

* **File**: `data/sample_product_price_history.csv`
* **Total Records**: 4,320 rows
* **Time Span**: 120 days (2026-05-24 to 2026-09-20)
* **Products Covered**: 12 distinct electronics products across categories (Smartphones, Laptops, Audio, Smart TVs, Wearables, Cameras)
* **Merchants**: Amazon, Flipkart, Croma
* **Currency**: INR (`₹`)

---

## 📋 Schema & Column Definitions

| Column | Data Type | Description | Example |
| :--- | :--- | :--- | :--- |
| `date` | `YYYY-MM-DD` (Date string) | Observation timestamp | `2026-05-24` |
| `product_id` | Integer (`int64`) | Unique identifier of the product | `1` |
| `product_name` | String | Descriptive name and specifications | `Apple iPhone 15 Pro (128GB)` |
| `price` | Float (`float64`) | Recorded price in INR for the given merchant and date | `128950.50` |
| `merchant` | String | E-commerce merchant platform | `Amazon` |
| `currency` | String | 3-letter currency code | `INR` |

---

## 🧹 Cleaning & Validation Rules Applied

1. **Date Validation**: Dates coerced to ISO-8601 `YYYY-MM-DD` standard. Any unparseable date is dropped.
2. **Numeric Price Validation**: Prices cast to numeric floats. Any record with non-numeric, null, zero, or negative price is filtered out.
3. **Missing Value Handling**: Records with null `date`, `price`, or `product_id` are completely removed.
4. **Outlier Filtering**: Heuristic filtering removes corrupt anomalies (< 0.1x or > 10x of product median price).
5. **Intra-Day Deduplication**: Ensures at most one price observation per product per merchant per date (latest record retained).
6. **Chronological Sorting**: Sorted primarily by `date` (ascending) and secondarily by `product_id` to strictly preserve temporal causality and prevent data leakage.
