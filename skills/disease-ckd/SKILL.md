---
name: disease-ckd
description: 慢性肾脏病（CKD）医生临床辅助与随访评估规程
---

1. 调用 `get_patient_summary`、`get_metric_trends` 和 `get_active_alerts` 读取脱敏患者专病快照与近期肾功能指标（eGFR、UACR、血肌酐 Scr）。
2. 严禁心算 KDIGO 肾功能分期与滤过率变化，必须运行 `scripts/calc_egfr_stage.py` 获取确定性分期评估结果（G1–G5）。
3. 调用 `search_clinical_knowledge` 检索 CKD 临床实践指南（如 KDIGO 指南）并严格标注 `[chunk:<id>]` 证据溯源。
4. 针对肾功能减退（eGFR < 60 mL/min/1.73m² 或 UACR >= 30 mg/g）及高危报警，调用 `create_intervention_draft` 生成保护肾功能、低盐低蛋白饮食或药物调整的随访干预草稿供医生签发。
