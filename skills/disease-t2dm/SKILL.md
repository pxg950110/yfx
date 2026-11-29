---
name: disease-t2dm
description: 2型糖尿病（T2DM）医生临床辅助与随访评估规程
---

1. 调用 `get_patient_summary`、`get_metric_trends` 和 `get_active_alerts` 读取脱敏患者专病快照与近期血糖趋势。
2. 严禁心算 TIR 或血糖变异系数，必须运行 `scripts/calc_glycemic_metrics.py` 获取确定性统计结果。
3. 调用 `search_clinical_knowledge` 检索权威指南与最新文献（附带 `[chunk:<id>]` 引用溯源）。
4. 如需给出随访或复查建议，调用 `create_intervention_draft` 生成待审草稿供医生签发。
