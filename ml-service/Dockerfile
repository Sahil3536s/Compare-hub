# CompareHub ML Service — Dockerfile
FROM python:3.11-slim

WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    MODEL_PATH=/app/pranav-ml/models/price_prediction_model.joblib

RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*

# Install dependencies first (layer caching)
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Copy only runtime application and training packages
COPY app/ ./app/
COPY training/ ./training/

# Create runtime directories including the Docker Compose read-only model mount target
RUN mkdir -p models data reports /app/pranav-ml/models

EXPOSE 8000

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
