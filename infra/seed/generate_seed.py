import argparse
import json
import random
from datetime import datetime, timedelta
from urllib import request


def build_synthetic_dataset(seed: int = 42, patient_count: int = 10) -> dict:
    rng = random.Random(seed)
    now = datetime(2026, 11, 28, 8, 0, 0)
    patients = []
    raw_events = []

    for i in range(patient_count):
        disease = "T2DM" if i % 2 == 0 else "HTN"
        patient_no = f"P-SEED-{i + 1:03d}"
        metrics = []
        for day_offset in range(0, 90, 3):
            ts = (now - timedelta(days=90 - day_offset)).isoformat()
            if disease == "T2DM":
                fbg = round(rng.uniform(5.2, 11.4), 1)
                metrics.append({"metricCode": "fasting_glucose", "value": fbg, "unit": "mmol/L", "measuredAt": ts})
                if day_offset % 30 == 0:
                    metrics.append({"metricCode": "hba1c", "value": round(rng.uniform(6.4, 9.2), 1), "unit": "%", "measuredAt": ts})
            else:
                sbp = round(rng.uniform(118, 168), 0)
                dbp = round(rng.uniform(74, 102), 0)
                metrics.append({"metricCode": "sbp", "value": sbp, "unit": "mmHg", "measuredAt": ts})
                metrics.append({"metricCode": "dbp", "value": dbp, "unit": "mmHg", "measuredAt": ts})

        patients.append({
            "patientNo": patient_no,
            "name": f"仿真患者{i + 1}",
            "gender": "M" if i % 2 == 0 else "F",
            "birthDate": f"{1955 + (i % 25)}-06-15",
            "phoneMasked": f"138****{1000 + i}",
            "diseaseCode": disease,
            "metrics": metrics,
        })
        raw_events.append({
            "sourceSystem": "EMR",
            "externalEventId": f"SEED-EMR-{i + 1}",
            "patientRef": patient_no,
            "eventType": "EMR",
            "payloadJson": json.dumps({"icd10": "E11.9" if disease == "T2DM" else "I10"}),
            "rawText": f"门诊记录: 患者确诊{'2型糖尿病，自测血糖波动' if disease == 'T2DM' else '原发性高血压，偶有晨起头晕'}。",
        })

    return {"patients": patients, "rawEvents": raw_events}


def load_into_api(base_url: str, dataset: dict) -> None:
    def post(path: str, payload: dict) -> dict:
        req = request.Request(
            f"{base_url.rstrip('/')}{path}",
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        with request.urlopen(req, timeout=10) as resp:
            return json.loads(resp.read().decode("utf-8"))

    for p in dataset["patients"]:
        created = post("/api/clinical/v1/patients", {
            "patientNo": p["patientNo"],
            "name": p["name"],
            "gender": p["gender"],
            "birthDate": p["birthDate"],
            "phoneMasked": p["phoneMasked"],
            "baselineJson": "{}",
        })
        post(f"/api/clinical/v1/patients/{created['id']}/enroll", {
            "diseaseCode": p["diseaseCode"],
            "doctorId": "DOC-SEED",
            "customTargetsJson": "{}",
        })
        for m in p["metrics"]:
            post("/api/clinical/v1/metrics/direct", {
                "patientId": created["id"],
                "diseaseCode": p["diseaseCode"],
                **m,
            })
    for evt in dataset["rawEvents"]:
        post("/api/clinical/v1/ingestion/events", evt)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", default="http://localhost:8081")
    parser.add_argument("--count", type=int, default=10)
    args = parser.parse_args()
    data = build_synthetic_dataset(patient_count=args.count)
    load_into_api(args.base_url, data)
    print(f"Loaded {len(data['patients'])} synthetic patients.")
