import os
from pathlib import Path
from dotenv import load_dotenv

load_dotenv()

# Base directory for the ml-service module
BASE_DIR: Path = Path(__file__).resolve().parent.parent


def _resolve_model_path(env_var: str, default_filename: str) -> str:
    """
    Resolve model and metadata file paths reliably:
    1. If an environment variable is set:
       - If absolute, resolve and use it directly.
       - If relative, check if it exists relative to current working directory;
         if not, resolve relative to BASE_DIR.
    2. If no environment variable is set, default to BASE_DIR / 'models' / default_filename.
    Returns the resolved path as a string.
    """
    val = os.getenv(env_var)
    if val:
        candidate = Path(val)
        if candidate.is_absolute():
            return str(candidate.resolve())
        if candidate.exists():
            return str(candidate.resolve())
        return str((BASE_DIR / candidate).resolve())
    return str((BASE_DIR / "models" / default_filename).resolve())


# Minimum number of real historical price observations required before ML prediction is attempted
MIN_HISTORY_POINTS: int = int(os.getenv("MIN_HISTORY_POINTS", "20"))

# FastAPI server settings
ML_SERVICE_HOST: str = os.getenv("ML_SERVICE_HOST", "0.0.0.0")
ML_SERVICE_PORT: int = int(os.getenv("ML_SERVICE_PORT", "8000"))

# Threshold (in %) for BUY_NOW / WAIT / HOLD recommendation
# If predicted change is more negative than -threshold%  → WAIT
# If predicted change is more positive than +threshold%  → BUY_NOW
# Otherwise → HOLD
BUY_WAIT_THRESHOLD_PCT: float = float(os.getenv("BUY_WAIT_THRESHOLD_PCT", "2.5"))

# File paths for saved model and metadata
MODEL_PATH: str = _resolve_model_path("MODEL_PATH", "price_prediction_model.joblib")
METADATA_PATH: str = _resolve_model_path("METADATA_PATH", "price_prediction_metadata.json")

