import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from generate_seed import build_synthetic_dataset


def test_generates_t2dm_and_htn_patients_with_90_days_series():
    dataset = build_synthetic_dataset(seed=42, patient_count=6)
    assert len(dataset["patients"]) == 6
    diseases = {p["diseaseCode"] for p in dataset["patients"]}
    assert diseases == {"T2DM", "HTN"}
    assert len(dataset["rawEvents"]) >= 6
    assert all(len(p["metrics"]) >= 30 for p in dataset["patients"])
