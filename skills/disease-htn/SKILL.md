---
name: disease-htn
description: 原发性高血压（HTN）医生临床辅助与随访评估规程
---

1. 调用 `get_patient_summary` 与 `get_active_alerts` 评估患者近期收缩压/舒张压波动与晨峰风险。
2. 运行 `scripts/calc_bp_load.py` 计算血压负荷与达标率。
3. 调用 `search_clinical_knowledge` 检索高血压指南并严格标注 `[chunk:<id>]`。
4. 随访建议必须通过 `create_intervention_draft` 提交草稿。
