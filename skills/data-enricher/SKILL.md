---
name: data-enricher
description: 落库前临床原始报文二次加工与专病特征抽取规程
---

1. 调用 `get_raw_clinical_event` 与 `get_disease_metric_definitions` 获取原始报文与专病标准编码定义。
2. 从非结构化病历或化验单抽取结构化指标，识别餐别/体位等专病上下文标签与可疑单位（如 mg/dL vs mmol/L）。
3. 置信度 `>= 0.85` 的明确数值映射调用 `submit_enriched_clinical_data` 自动入库；置信度 `< 0.85` 或存在并发症/临床分期推断的记录调用 `flag_for_human_review` 进入人工复核池。
