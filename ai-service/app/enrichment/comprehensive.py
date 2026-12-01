"""全维临床实体抽取器与综合富集服务实现。

包含：
1. ComprehensiveClinicalBundle 结构化临床数据包领域模型
2. RuleBasedClinicalExtractor 基于中文临床医学规则与正则的高准确度抽取器
3. AnthropicComprehensiveExtractor 官方 Anthropic SDK 结构化抽取器与安全拒答保护（含降级到规则引擎的故障兜底）
4. ComprehensiveEnrichmentService 置信度门禁（0.85）分流服务
"""

from datetime import datetime
import json
import logging
import re
from typing import Protocol

import anthropic
from pydantic import BaseModel, Field

from app.config import settings
from app.enrichment.service import CoreServiceBridge

logger = logging.getLogger(__name__)


def _to_iso_datetime(val: str | None) -> str:
    """将多种中文或常见日期时间格式归一化为 ISO 8601 (YYYY-MM-DDTHH:MM:SS)。"""
    if not val:
        return datetime.now().strftime("%Y-%m-%dT00:00:00")
    val = val.strip().replace("年", "-").replace("月", "-").replace("日", "").replace("/", "-")
    parts = val.split()
    date_part = parts[0]
    time_part = parts[1] if len(parts) > 1 else "00:00:00"

    sub_parts = date_part.split("-")
    if len(sub_parts) == 3:
        year, month, day = sub_parts[0], sub_parts[1].zfill(2), sub_parts[2].zfill(2)
        date_part = f"{year}-{month}-{day}"

    t_parts = time_part.split(":")
    if len(t_parts) == 2:
        time_part = f"{t_parts[0].zfill(2)}:{t_parts[1].zfill(2)}:00"
    elif len(t_parts) == 3:
        time_part = f"{t_parts[0].zfill(2)}:{t_parts[1].zfill(2)}:{t_parts[2].zfill(2)}"

    return f"{date_part}T{time_part}"


def _to_iso_date(val: str | None) -> str:
    """将日期字符串归一化为 YYYY-MM-DD。"""
    iso_dt = _to_iso_datetime(val)
    return iso_dt.split("T")[0]


class ComprehensiveClinicalBundle(BaseModel):
    """全维临床数据包实体，与 Core 服务原子提交数据结构对称。"""

    encounter: dict | None = None
    diagnoses: list[dict] = Field(default_factory=list)
    medications: list[dict] = Field(default_factory=list)
    reports: list[dict] = Field(default_factory=list)
    documents: list[dict] = Field(default_factory=list)
    metrics: list[dict] = Field(default_factory=list)
    confidence: float = 0.0
    evidence_excerpt: str = ""
    normalized_terms: list[str] = Field(default_factory=list)

    def to_commit_payload(
        self,
        patient_id: int | None = None,
        patient_pseudo_id: str | None = None,
        connector_id: int | None = None,
        batch_no: str | None = None,
        raw_event_id: int | None = None,
    ) -> dict:
        """转换为 Core 服务 commit-bundle 接口所需的 camelCase JSON 字典载荷。"""
        enc = None
        if self.encounter:
            enc = dict(self.encounter)
            if raw_event_id is not None and "rawEventId" not in enc:
                enc["rawEventId"] = raw_event_id

        diags = []
        for d in self.diagnoses:
            item = dict(d)
            if raw_event_id is not None and "rawEventId" not in item:
                item["rawEventId"] = raw_event_id
            diags.append(item)

        meds = []
        for m in self.medications:
            item = dict(m)
            if raw_event_id is not None and "rawEventId" not in item:
                item["rawEventId"] = raw_event_id
            meds.append(item)

        reps = []
        for r in self.reports:
            item = dict(r)
            if raw_event_id is not None and "rawEventId" not in item:
                item["rawEventId"] = raw_event_id
            reps.append(item)

        docs = []
        for doc in self.documents:
            item = dict(doc)
            if raw_event_id is not None and "rawEventId" not in item:
                item["rawEventId"] = raw_event_id
            docs.append(item)

        mets = []
        for met in self.metrics:
            item = dict(met)
            if raw_event_id is not None and "rawEventId" not in item:
                item["rawEventId"] = raw_event_id
            mets.append(item)

        return {
            "patientId": patient_id,
            "patientPseudoId": patient_pseudo_id,
            "encounter": enc,
            "diagnoses": diags,
            "medications": meds,
            "reports": reps,
            "documents": docs,
            "metrics": mets,
            "connectorId": connector_id,
            "batchNo": batch_no,
        }


class ComprehensiveClinicalExtractor(Protocol):
    """临床全维抽取器协议接口。"""

    def extract(self, raw_text: str, disease_code: str = "T2DM") -> ComprehensiveClinicalBundle:
        """从非结构化文本中抽取包含就诊、诊断、用药、检验、病历、指标的完整临床包。"""
        ...


DRUG_NORMALIZATION_MAP: dict[str, str] = {
    # 降糖药
    "拜唐苹": "阿卡波糖",
    "阿卡波糖": "阿卡波糖",
    "格华止": "二甲双胍",
    "二甲双胍": "二甲双胍",
    "美吡达": "格列吡嗪",
    "格列吡嗪": "格列吡嗪",
    "亚莫利": "格列美脲",
    "格列美脲": "格列美脲",
    "诺和龙": "瑞格列奈",
    "瑞格列奈": "瑞格列奈",
    "安达唐": "达格列净",
    "达格列净": "达格列净",
    "欧唐宁": "利格列汀",
    "利格列汀": "利格列汀",
    "捷诺维": "西格列汀",
    "西格列汀": "西格列汀",
    "诺和力": "利拉鲁肽",
    "利拉鲁肽": "利拉鲁肽",
    "诺和灵": "人胰岛素",
    "优泌林": "人胰岛素",
    "来得时": "甘精胰岛素",
    "甘精胰岛素": "甘精胰岛素",
    # 降压药
    "络活喜": "氨氯地平",
    "氨氯地平": "氨氯地平",
    "拜新同": "硝苯地平控释片",
    "硝苯地平": "硝苯地平",
    "安博维": "厄贝沙坦",
    "厄贝沙坦": "厄贝沙坦",
    "代文": "缬沙坦",
    "缬沙坦": "缬沙坦",
    "科素亚": "氯沙坦钾",
    "氯沙坦": "氯沙坦钾",
    "傲坦": "奥美沙坦酯",
    "奥美沙坦": "奥美沙坦酯",
    "倍他乐克": "美托洛尔",
    "美托洛尔": "美托洛尔",
    # 调脂与抗血小板
    "立普妥": "阿托伐他汀",
    "阿托伐他汀": "阿托伐他汀",
    "可定": "瑞舒伐他汀",
    "瑞舒伐他汀": "瑞舒伐他汀",
    "波立维": "氯吡格雷",
    "氯吡格雷": "氯吡格雷",
    "拜阿司匹林": "阿司匹林",
    "阿司匹林": "阿司匹林",
    # 国际通用名与常见商品名
    "Metformin": "二甲双胍",
    "metformin": "二甲双胍",
    "Glucophage": "二甲双胍",
    "Acarbose": "阿卡波糖",
    "acarbose": "阿卡波糖",
    "Glucobay": "阿卡波糖",
    "Amlodipine": "氨氯地平",
    "amlodipine": "氨氯地平",
    "Norvasc": "氨氯地平",
    "Irbesartan": "厄贝沙坦",
    "irbesartan": "厄贝沙坦",
    "Avapro": "厄贝沙坦",
    "Dapagliflozin": "达格列净",
    "dapagliflozin": "达格列净",
    "Forxiga": "达格列净",
}

DIAGNOSIS_RULES: list[tuple[re.Pattern, str, str]] = [
    (re.compile(r"E11\.2|2型糖尿病性肾病|2型糖尿病伴肾病|糖尿病性肾病|糖尿病肾病", re.I), "E11.2", "2型糖尿病性肾病"),
    (re.compile(r"E11\.9|2型糖尿病|非胰岛素依赖型糖尿病", re.I), "E11.9", "2型糖尿病"),
    (re.compile(r"原发性高血压3级|原发性高血压三级|高血压3级|高血压三级"), "I10", "原发性高血压3级"),
    (re.compile(r"I10|原发性高血压|高血压|Hypertension", re.I), "I10", "原发性高血压"),
    (re.compile(r"N18\.3|慢性肾脏病3期|慢性肾病3期|CKD\s*3期", re.I), "N18.3", "慢性肾脏病3期"),
    (re.compile(r"N18\.4|慢性肾脏病4期|慢性肾病4期|CKD\s*4期", re.I), "N18.4", "慢性肾脏病4期"),
    (re.compile(r"N18\.5|慢性肾脏病5期|慢性肾病5期|CKD\s*5期", re.I), "N18.5", "慢性肾脏病5期"),
    (re.compile(r"N18\.9|慢性肾脏病|慢性肾衰竭|慢性肾功能不全|Chronic Kidney Disease", re.I), "N18.9", "慢性肾脏病"),
    (re.compile(r"I25\.1|冠状动脉粥样硬化性心脏病|冠心病", re.I), "I25.1", "冠状动脉粥样硬化性心脏病"),
    (re.compile(r"I63\.9|脑梗死|急性脑梗死|脑梗塞", re.I), "I63.9", "脑梗死"),
]


class RuleBasedClinicalExtractor:
    """基于临床医学规则与正则的确定性高准确度全维抽取器。"""

    def extract(self, raw_text: str, disease_code: str = "T2DM") -> ComprehensiveClinicalBundle:
        """从非结构化文本中提取就诊、诊断、医嘱、检验、病历、指标与置信度。"""
        if not raw_text or not raw_text.strip():
            return ComprehensiveClinicalBundle(confidence=0.0)

        evidence_parts: list[str] = []
        normalized_terms: list[str] = []

        # 1. 抽取就诊信息
        enc_no_match = re.search(r"(?:就诊号|住院号|门诊号|病案号|Inpatient\s*No|Encounter\s*No)\s*[:：=]?\s*([A-Za-z0-9_-]+)", raw_text, re.I)
        dept_match = re.search(r"(?:科室|就诊科室|科别|Dept|Department)\s*[:：=]?\s*([一-龥A-Za-z\s]+(?:科|病区|Department)?)", raw_text, re.I)
        doctor_match = re.search(r"(?:主治医师|经治医师|医生|医师|Doctor|Physician)\s*[:：=]?\s*([一-龥A-Za-z\.\s]{2,15})", raw_text, re.I)
        visit_match = re.search(
            r"(?:入院日期|就诊日期|就诊时间|入院时间|Admission\s*Date|Visit\s*Date)\s*[:：=]?\s*(\d{4}[-/年]\d{1,2}[-/月]\d{1,2}(?:\s*\d{1,2}:\d{1,2}(?::\d{1,2})?)?)",
            raw_text,
            re.I,
        )
        discharge_match = re.search(
            r"(?:出院日期|出院时间|Discharge\s*Date)\s*[:：=]?\s*(\d{4}[-/年]\d{1,2}[-/月]\d{1,2}(?:\s*\d{1,2}:\d{1,2}(?::\d{1,2})?)?)",
            raw_text,
            re.I,
        )
        complaint_match = re.search(r"(?:主诉|主要症状)\s*[:：=]?\s*([^\n；。]+)", raw_text)

        encounter: dict | None = None
        has_encounter = False
        if enc_no_match or dept_match or visit_match:
            has_encounter = True
            enc_type = "INPATIENT" if ("住院" in raw_text or "出院" in raw_text or "inpatient" in raw_text.lower()) else "OUTPATIENT"
            v_at = _to_iso_datetime(visit_match.group(1) if visit_match else None)
            d_at = _to_iso_datetime(discharge_match.group(1)) if discharge_match else None
            encounter = {
                "encounterNo": enc_no_match.group(1) if enc_no_match else f"ENC-{datetime.now().strftime('%Y%m%d%H%M%S')}",
                "encounterType": enc_type,
                "department": dept_match.group(1) if dept_match else "综合内科",
                "attendingDoctor": doctor_match.group(1) if doctor_match else None,
                "visitAt": v_at,
                "dischargeAt": d_at,
                "chiefComplaint": complaint_match.group(1).strip() if complaint_match else None,
            }
            evidence_parts.append(f"就诊: {encounter['encounterNo']} ({encounter['department']})")

        ref_time = encounter["visitAt"] if encounter else datetime.now().strftime("%Y-%m-%dT00:00:00")
        ref_date = ref_time.split("T")[0]

        # 2. 诊断抽取与 ICD-10 映射
        diagnoses: list[dict] = []
        seen_icds: set[str] = set()

        for pattern, icd_code, default_name in DIAGNOSIS_RULES:
            match = pattern.search(raw_text)
            if match and icd_code not in seen_icds:
                seen_icds.add(icd_code)
                diag_name = match.group(0)
                # 若包含特定更精确名称则采纳
                if icd_code == "E11.2":
                    diag_name = "2型糖尿病性肾病"
                elif icd_code == "E11.9":
                    diag_name = "2型糖尿病"
                elif icd_code == "I10":
                    diag_name = "原发性高血压3级" if ("3级" in raw_text or "三级" in raw_text) else "原发性高血压"
                elif icd_code == "N18.3":
                    diag_name = "慢性肾脏病3期"

                diag_type = "PRIMARY" if len(diagnoses) == 0 else "COMORBIDITY"
                diagnoses.append({
                    "icd10Code": icd_code,
                    "diseaseName": diag_name,
                    "diagnosisType": diag_type,
                    "diagnosedAt": ref_time,
                    "sourceStatus": "AI_EXTRACTED",
                })
                normalized_terms.append(f"ICD10:{icd_code}")
                evidence_parts.append(f"诊断: {diag_name}({icd_code})")

        # 3. 用药医嘱抽取与商品名通用名归一化
        medications: list[dict] = []
        seen_drugs: set[str] = set()

        # 按药品品牌名/通用名长短降序匹配
        sorted_drug_keys = sorted(DRUG_NORMALIZATION_MAP.keys(), key=len, reverse=True)
        for drug_key in sorted_drug_keys:
            if drug_key.lower() in seen_drugs or DRUG_NORMALIZATION_MAP[drug_key] in seen_drugs:
                continue
            is_ascii = drug_key.isascii()
            if is_ascii:
                pattern = re.compile(rf"\b{re.escape(drug_key)}\b([^\n；。，]*)", re.I)
            else:
                pattern = re.compile(rf"{re.escape(drug_key)}([^\n；。，]*)")
            match = pattern.search(raw_text)
            if match:
                suffix = match.group(1)
                generic_name = DRUG_NORMALIZATION_MAP[drug_key]
                seen_drugs.add(drug_key.lower())
                seen_drugs.add(generic_name)

                # 抽取剂量
                dosage_match = re.search(r"(\d+(?:\.\d+)?\s*(?:mg|g|片|粒|ml|IU|单位))", suffix)
                dosage = dosage_match.group(1) if dosage_match else "适量"

                # 抽取频次
                freq_match = re.search(r"(tid|bid|qd|qid|qn|prn|每日[1-4一二三四]次|每天[1-4一二三四]次|每晚一次)", suffix, re.I)
                frequency = freq_match.group(1) if freq_match else "qd"

                # 抽取给药途径
                route_match = re.search(r"(口服|皮下注射|静脉滴注|静滴|肌注|外用)", suffix)
                route = route_match.group(1) if route_match else "口服"

                medications.append({
                    "drugName": drug_key,
                    "genericName": generic_name,
                    "dosage": dosage,
                    "frequency": frequency,
                    "route": route,
                    "startDate": ref_date,
                    "endDate": None,
                    "status": "AI_EXTRACTED",
                })
                normalized_terms.append(f"DRUG:{generic_name}")
                evidence_parts.append(f"用药: {drug_key}->{generic_name} {dosage} {frequency}")

        # 4. 检验检查与生理指标抽取
        metrics: list[dict] = []

        # HbA1c
        hba1c_match = re.search(r"(?:HbA1c|糖化血红蛋白|糖化)\s*[:：=]?\s*(\d+(?:\.\d+)?)\s*%?", raw_text, re.I)
        if hba1c_match:
            val = float(hba1c_match.group(1))
            metrics.append({
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": "HbA1c",
                "sourceUnit": "%",
                "value": val,
                "measuredAt": ref_time,
                "source": "AI_EXTRACTION",
                "processedBy": "RULE_BASED",
                "contextTagsJson": json.dumps({"tags": ["glycemic", "lab"]}, ensure_ascii=False),
            })
            normalized_terms.append("METRIC:HbA1c")
            evidence_parts.append(f"HbA1c: {val}%")

        # FBG / 血糖
        fbg_match = re.search(r"(?:FBG|空腹血糖|血糖)\s*[:：=]?\s*(\d+(?:\.\d+)?)\s*(?:mmol/[lL])?", raw_text, re.I)
        if fbg_match:
            val = float(fbg_match.group(1))
            metrics.append({
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": "fasting_glucose",
                "sourceUnit": "mmol/L",
                "value": val,
                "measuredAt": ref_time,
                "source": "AI_EXTRACTION",
                "processedBy": "RULE_BASED",
                "contextTagsJson": json.dumps({"tags": ["glycemic", "lab"]}, ensure_ascii=False),
            })
            normalized_terms.append("METRIC:fasting_glucose")
            evidence_parts.append(f"FBG: {val}mmol/L")

        # eGFR
        egfr_match = re.search(
            r"(?:eGFR|估算肾小球滤过率)\s*[:：=]?\s*(\d+(?:\.\d+)?)\s*(?:mL/min(?:/1\.73m2)?)?",
            raw_text,
            re.I,
        )
        if egfr_match:
            val = float(egfr_match.group(1))
            metrics.append({
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": "eGFR",
                "sourceUnit": "mL/min/1.73m2",
                "value": val,
                "measuredAt": ref_time,
                "source": "AI_EXTRACTION",
                "processedBy": "RULE_BASED",
                "contextTagsJson": json.dumps({"tags": ["renal", "lab"]}, ensure_ascii=False),
            })
            normalized_terms.append("METRIC:eGFR")
            evidence_parts.append(f"eGFR: {val}")

        # UACR
        uacr_match = re.search(
            r"(?:UACR|尿微量白蛋白/肌酐比值|尿微量白蛋白肌酐比)\s*[:：=]?\s*(\d+(?:\.\d+)?)\s*(?:mg/g)?",
            raw_text,
            re.I,
        )
        if uacr_match:
            val = float(uacr_match.group(1))
            metrics.append({
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": "UACR",
                "sourceUnit": "mg/g",
                "value": val,
                "measuredAt": ref_time,
                "source": "AI_EXTRACTION",
                "processedBy": "RULE_BASED",
                "contextTagsJson": json.dumps({"tags": ["renal", "lab"]}, ensure_ascii=False),
            })
            normalized_terms.append("METRIC:UACR")
            evidence_parts.append(f"UACR: {val}")

        # 血压
        bp_match = re.search(r"(?:血压|BP)\s*[:：=]?\s*(\d{2,3})\s*/\s*(\d{2,3})\s*(?:mmHg)?", raw_text, re.I)
        if bp_match:
            sbp = float(bp_match.group(1))
            dbp = float(bp_match.group(2))
            metrics.append({
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": "sbp",
                "sourceUnit": "mmHg",
                "value": sbp,
                "measuredAt": ref_time,
                "source": "AI_EXTRACTION",
                "processedBy": "RULE_BASED",
                "contextTagsJson": json.dumps({"tags": ["vital", "bp"]}, ensure_ascii=False),
            })
            metrics.append({
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": "dbp",
                "sourceUnit": "mmHg",
                "value": dbp,
                "measuredAt": ref_time,
                "source": "AI_EXTRACTION",
                "processedBy": "RULE_BASED",
                "contextTagsJson": json.dumps({"tags": ["vital", "bp"]}, ensure_ascii=False),
            })
            normalized_terms.extend(["METRIC:sbp", "METRIC:dbp"])
            evidence_parts.append(f"BP: {int(sbp)}/{int(dbp)}mmHg")

        # 5. 生成报告与文书
        reports: list[dict] = []
        if metrics:
            abnormal = "NORMAL"
            for m in metrics:
                code, v = m["externalCode"], m["value"]
                if code == "HbA1c" and v > 7.0:
                    abnormal = "ABNORMAL"
                elif code == "fasting_glucose" and (v > 7.0 or v < 3.9):
                    abnormal = "ABNORMAL"
                elif code == "eGFR" and v < 60.0:
                    abnormal = "ABNORMAL"
                elif code == "UACR" and v > 30.0:
                    abnormal = "ABNORMAL"
                elif code == "sbp" and v >= 140.0:
                    abnormal = "ABNORMAL"

            reports.append({
                "reportType": "LAB",
                "reportName": "临床实验室检验与生命体征汇总结算",
                "summaryText": f"规则引擎提取 {len(metrics)} 项临床指标",
                "itemsJson": json.dumps(
                    [{"code": m["externalCode"], "value": m["value"], "unit": m["sourceUnit"]} for m in metrics],
                    ensure_ascii=False,
                ),
                "reportedAt": ref_time,
                "abnormalFlag": abnormal,
            })

        documents: list[dict] = []
        doc_type = "DISCHARGE" if "出院" in raw_text else ("ADMISSION" if "入院" in raw_text else "OUTPATIENT_NOTE")
        doc_title = "出院记录小结" if doc_type == "DISCHARGE" else "临床病历文书"
        documents.append({
            "docType": doc_type,
            "title": doc_title,
            "contentText": raw_text.strip(),
            "structuredJson": json.dumps({
                "diagnosesCount": len(diagnoses),
                "medicationsCount": len(medications),
                "metricsCount": len(metrics),
            }, ensure_ascii=False),
            "authoredAt": ref_time,
        })

        # 6. 计算置信度评分
        # 拥有诊断 (+0.35)、用药 (+0.25)、指标 (+0.25)、就诊信息 (+0.10)
        score = 0.0
        if len(diagnoses) >= 2:
            score += 0.35
        elif len(diagnoses) == 1:
            score += 0.20

        if len(medications) >= 2:
            score += 0.25
        elif len(medications) == 1:
            score += 0.15

        if len(metrics) >= 3:
            score += 0.25
        elif len(metrics) >= 1:
            score += 0.15

        if has_encounter:
            score += 0.10

        confidence = round(min(1.0, score), 2)
        excerpt = "; ".join(evidence_parts) if evidence_parts else raw_text[:200]

        return ComprehensiveClinicalBundle(
            encounter=encounter,
            diagnoses=diagnoses,
            medications=medications,
            reports=reports,
            documents=documents,
            metrics=metrics,
            confidence=confidence,
            evidence_excerpt=excerpt,
            normalized_terms=list(dict.fromkeys(normalized_terms)),
        )


class AnthropicComprehensiveExtractor:
    """使用 Anthropic SDK 对复杂非结构化临床文本进行全维抽取与结构化转译。

    调用失败（网络异常、SDK 错误、响应解析失败等）时自动降级为
    RuleBasedClinicalExtractor 规则引擎抽取，保证抽取链路永不因 AI 通道故障而中断。
    """

    def __init__(self, client: anthropic.Anthropic | None = None) -> None:
        self._client = client or anthropic.Anthropic()
        self._fallback = RuleBasedClinicalExtractor()

    def extract(self, raw_text: str, disease_code: str = "T2DM") -> ComprehensiveClinicalBundle:
        """调用 Anthropic API 抽取全维临床数据包，处理模型拒答并兜底降级规则引擎。"""
        try:
            resp = self._client.beta.messages.create(
                model=settings.anthropic_model_primary,
                max_tokens=4096,
                betas=["server-side-fallback-2026-07-01"],
                fallbacks="default",
                thinking={"type": "adaptive"},
                output_config={
                    "effort": "medium",
                    "format": {"type": "json_schema", "schema": ComprehensiveClinicalBundle.model_json_schema()},
                },
                messages=[{
                    "role": "user",
                    "content": (
                        f"专病: {disease_code}\n原始病历文书:\n{raw_text}\n"
                        "请完整提取就诊、ICD-10诊断、标准化用药（商品名归一至通用名）、检验指标、文书摘要与置信度(0.0-1.0)。"
                    ),
                }],
            )
        except anthropic.APIError as exc:
            logger.error("Anthropic 抽取调用失败，降级为规则引擎抽取: %s", exc)
            return self._fallback.extract(raw_text, disease_code)
        except Exception as exc:
            logger.error("Anthropic 抽取调用发生未预期异常，降级为规则引擎抽取: %s", exc)
            return self._fallback.extract(raw_text, disease_code)

        if resp.stop_reason == "refusal":
            return ComprehensiveClinicalBundle(
                confidence=0.0,
                evidence_excerpt=raw_text[:200],
            )
        try:
            text = "".join(b.text for b in resp.content if getattr(b, "type", None) == "text" or hasattr(b, "text"))
            return ComprehensiveClinicalBundle.model_validate_json(text)
        except Exception as exc:
            logger.error("Anthropic 抽取响应解析失败，降级为规则引擎抽取: %s", exc)
            return self._fallback.extract(raw_text, disease_code)


class ComprehensiveEnrichmentService:
    """全维临床数据富集领域服务，严格执行置信度门禁 (0.85) 自动落库或分流人工审核。"""

    CONFIDENCE_THRESHOLD = 0.85

    def __init__(self, extractor: ComprehensiveClinicalExtractor, bridge: CoreServiceBridge) -> None:
        self._extractor = extractor
        self._bridge = bridge

    def process_bundle(
        self,
        raw_text: str,
        disease_code: str = "T2DM",
        patient_id: int | None = None,
        patient_pseudo_id: str | None = None,
        raw_event_id: int | None = None,
        connector_id: int | None = None,
        batch_no: str | None = None,
        force_commit: bool = False,
    ) -> dict:
        """从原始文本中抽取全维临床数据包并按置信度门禁分流。"""
        bundle = self._extractor.extract(raw_text, disease_code)
        payload = bundle.to_commit_payload(
            patient_id=patient_id,
            patient_pseudo_id=patient_pseudo_id,
            connector_id=connector_id,
            batch_no=batch_no,
            raw_event_id=raw_event_id,
        )

        if bundle.confidence >= self.CONFIDENCE_THRESHOLD or force_commit:
            res = self._bridge.commit_clinical_bundle(payload)
            return {
                "route": "AUTO_COMMITTED",
                "confidence": bundle.confidence,
                "bundle": bundle,
                "result": res,
            }

        if patient_id is None:
            raise ValueError(
                "patient_id 为必填项：低置信度 (<0.85) 数据包需分流人工审核，"
                "审核标记必须归属到具体患者，请先指定 patient_id 后重试"
            )

        flag_payload = {
            "rawEventId": raw_event_id,
            "patientId": patient_id,
            "diseaseCode": disease_code,
            "proposedPayloadJson": json.dumps(payload, ensure_ascii=False),
            "inferredTagsJson": json.dumps(bundle.normalized_terms, ensure_ascii=False),
            "confidence": bundle.confidence,
            "evidenceExcerpt": bundle.evidence_excerpt or raw_text[:200],
        }
        res = self._bridge.flag_for_review(flag_payload)
        return {
            "route": "FLAGGED_FOR_REVIEW",
            "confidence": bundle.confidence,
            "bundle": bundle,
            "result": res,
        }
