import argparse
import json
import random
from datetime import datetime, timedelta
from urllib import request


def build_synthetic_dataset(seed: int = 42, patient_count: int = 10, mode: str = "basic") -> dict:
    rng = random.Random(seed)
    now = datetime(2026, 11, 28, 8, 0, 0)

    if mode == "basic":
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

    # Full domain synthetic generation (T2DM, HTN, CKD, COMORBID)
    cohort_diseases = ["T2DM", "HTN", "CKD", "COMORBID"]
    patients = []
    raw_events = []

    for i in range(patient_count):
        disease = cohort_diseases[i % len(cohort_diseases)]
        patient_no = f"P-FULL-{i + 1:03d}"
        name = f"全维仿真患者{i + 1}"
        gender = "M" if i % 2 == 0 else "F"
        birth_date = f"{1950 + (i % 30):04d}-{((i % 12) + 1):02d}-{((i % 28) + 1):02d}"
        phone_masked = f"138****{2000 + i:04d}"

        # 2-4 encounters
        enc_count = 2 + (i % 3)
        encounters = []
        diagnoses = []
        medications = []
        reports = []
        documents = []
        metrics = []

        # Diagnoses matching disease
        if disease == "T2DM":
            diagnoses.append({"icd10Code": "E11.9", "diseaseName": "2型糖尿病", "diagnosisType": "PRIMARY", "diagnosedAt": (now - timedelta(days=90)).isoformat(), "sourceStatus": "CONFIRMED"})
            medications.append({"drugName": "二甲双胍片", "genericName": "盐酸二甲双胍", "dosage": "0.5g", "frequency": "TID", "route": "口服", "startDate": (now - timedelta(days=90)).strftime("%Y-%m-%d"), "status": "ACTIVE"})
        elif disease == "HTN":
            diagnoses.append({"icd10Code": "I10", "diseaseName": "原发性高血压", "diagnosisType": "PRIMARY", "diagnosedAt": (now - timedelta(days=90)).isoformat(), "sourceStatus": "CONFIRMED"})
            medications.append({"drugName": "苯磺酸氨氯地平片", "genericName": "氨氯地平", "dosage": "5mg", "frequency": "QD", "route": "口服", "startDate": (now - timedelta(days=90)).strftime("%Y-%m-%d"), "status": "ACTIVE"})
        elif disease == "CKD":
            diagnoses.append({"icd10Code": "N18.3", "diseaseName": "慢性肾脏病3期", "diagnosisType": "PRIMARY", "diagnosedAt": (now - timedelta(days=90)).isoformat(), "sourceStatus": "CONFIRMED"})
            medications.append({"drugName": "氯沙坦钾片", "genericName": "氯沙坦钾", "dosage": "50mg", "frequency": "QD", "route": "口服", "startDate": (now - timedelta(days=90)).strftime("%Y-%m-%d"), "status": "ACTIVE"})
        else: # COMORBID
            diagnoses.append({"icd10Code": "E11.2+", "diseaseName": "2型糖尿病伴肾并发症", "diagnosisType": "PRIMARY", "diagnosedAt": (now - timedelta(days=90)).isoformat(), "sourceStatus": "CONFIRMED"})
            diagnoses.append({"icd10Code": "I10", "diseaseName": "原发性高血压", "diagnosisType": "COMORBIDITY", "diagnosedAt": (now - timedelta(days=90)).isoformat(), "sourceStatus": "CONFIRMED"})
            diagnoses.append({"icd10Code": "N18.3", "diseaseName": "慢性肾脏病3期", "diagnosisType": "COMORBIDITY", "diagnosedAt": (now - timedelta(days=90)).isoformat(), "sourceStatus": "CONFIRMED"})
            medications.append({"drugName": "二甲双胍片", "genericName": "盐酸二甲双胍", "dosage": "0.5g", "frequency": "TID", "route": "口服", "startDate": (now - timedelta(days=90)).strftime("%Y-%m-%d"), "status": "ACTIVE"})
            medications.append({"drugName": "苯磺酸氨氯地平片", "genericName": "氨氯地平", "dosage": "5mg", "frequency": "QD", "route": "口服", "startDate": (now - timedelta(days=90)).strftime("%Y-%m-%d"), "status": "ACTIVE"})

        for enc_idx in range(enc_count):
            offset = 90 - (enc_idx * (90 // enc_count))
            enc_ts = (now - timedelta(days=offset)).isoformat()
            enc_no = f"ENC-FULL-{i + 1:03d}-{enc_idx + 1}"
            encounters.append({
                "encounterNo": enc_no,
                "encounterType": "OUTPATIENT" if enc_idx == 0 else "FOLLOWUP",
                "department": "内分泌科" if disease in ("T2DM", "COMORBID") else ("心血管科" if disease == "HTN" else "肾内科"),
                "attendingDoctor": f"主任医师-{disease}",
                "visitAt": enc_ts,
                "chiefComplaint": f"全维仿真{disease}门诊随访与慢病评估",
            })
            reports.append({
                "reportType": "LAB",
                "reportName": f"{disease}常规生化与专病检测",
                "summaryText": "检验报告：指标呈现典型慢病特征，给予定期随访监控。",
                "itemsJson": json.dumps({"fbg": 7.8, "sbp": 145}),
                "reportedAt": (now - timedelta(days=offset, hours=-1)).isoformat(),
                "abnormalFlag": "ABNORMAL" if enc_idx == 0 else "NORMAL",
            })
            documents.append({
                "docType": "OUTPATIENT_NOTE",
                "title": f"{disease}专病门诊病历记录",
                "contentText": f"患者因{disease}就诊，专科查体平稳，心肺腹未见明显异常，制定个体化用药与生活方式干预方案。",
                "structuredJson": "{}",
                "authoredAt": (now - timedelta(days=offset, hours=-2)).isoformat(),
            })

        for day_offset in range(0, 90, 5):
            m_ts = (now - timedelta(days=90 - day_offset)).isoformat()
            if disease == "T2DM":
                metrics.append({"metricCode": "fasting_glucose", "value": round(rng.uniform(5.5, 10.5), 1), "unit": "mmol/L", "measuredAt": m_ts, "diseaseCode": "T2DM"})
                if day_offset % 30 == 0:
                    metrics.append({"metricCode": "hba1c", "value": round(rng.uniform(6.5, 9.0), 1), "unit": "%", "measuredAt": m_ts, "diseaseCode": "T2DM"})
            elif disease == "HTN":
                metrics.append({"metricCode": "sbp", "value": round(rng.uniform(120, 165), 0), "unit": "mmHg", "measuredAt": m_ts, "diseaseCode": "HTN"})
                metrics.append({"metricCode": "dbp", "value": round(rng.uniform(75, 100), 0), "unit": "mmHg", "measuredAt": m_ts, "diseaseCode": "HTN"})
            elif disease == "CKD":
                metrics.append({"metricCode": "egfr", "value": round(rng.uniform(40, 70), 1), "unit": "mL/min/1.73m2", "measuredAt": m_ts, "diseaseCode": "CKD"})
                metrics.append({"metricCode": "uacr", "value": round(rng.uniform(40, 120), 1), "unit": "mg/g", "measuredAt": m_ts, "diseaseCode": "CKD"})
            else: # COMORBID
                metrics.append({"metricCode": "fasting_glucose", "value": round(rng.uniform(5.5, 10.0), 1), "unit": "mmol/L", "measuredAt": m_ts, "diseaseCode": "T2DM"})
                metrics.append({"metricCode": "sbp", "value": round(rng.uniform(125, 160), 0), "unit": "mmHg", "measuredAt": m_ts, "diseaseCode": "HTN"})
                metrics.append({"metricCode": "dbp", "value": round(rng.uniform(78, 98), 0), "unit": "mmHg", "measuredAt": m_ts, "diseaseCode": "HTN"})
                metrics.append({"metricCode": "egfr", "value": round(rng.uniform(42, 68), 1), "unit": "mL/min/1.73m2", "measuredAt": m_ts, "diseaseCode": "CKD"})
                metrics.append({"metricCode": "uacr", "value": round(rng.uniform(45, 110), 1), "unit": "mg/g", "measuredAt": m_ts, "diseaseCode": "CKD"})

        patients.append({
            "patientNo": patient_no,
            "name": name,
            "gender": gender,
            "birthDate": birth_date,
            "phoneMasked": phone_masked,
            "diseaseCode": disease,
            "encounters": encounters,
            "diagnoses": diagnoses,
            "medications": medications,
            "reports": reports,
            "documents": documents,
            "metrics": metrics,
        })
        raw_events.append({
            "sourceSystem": "EMR",
            "externalEventId": f"FULL-EMR-{i + 1}",
            "patientRef": patient_no,
            "eventType": "EMR",
            "payloadJson": json.dumps({"disease": disease, "patientNo": patient_no}),
            "rawText": f"全维临床事件: {disease}患者综合门诊档案",
        })

    return {"patients": patients, "rawEvents": raw_events}


def load_into_api(base_url: str, dataset: dict, mode: str = "basic") -> None:
    def post(path: str, payload: dict) -> dict:
        req = request.Request(
            f"{base_url.rstrip('/')}{path}",
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        with request.urlopen(req, timeout=15) as resp:
            return json.loads(resp.read().decode("utf-8"))

    if mode == "full":
        post("/api/clinical/v1/datacenter/synthetic-factory", {
            "patientCount": len(dataset["patients"]),
            "days": 90,
            "includeUnstructuredNotes": True,
        })
        return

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
    parser.add_argument("--count", "--patient-count", dest="count", type=int, default=10)
    parser.add_argument("--mode", choices=["basic", "full"], default="basic")
    args = parser.parse_args()
    data = build_synthetic_dataset(patient_count=args.count, mode=args.mode)
    load_into_api(args.base_url, data, mode=args.mode)
    print(f"Loaded {len(data['patients'])} synthetic patients in {args.mode} mode.")
