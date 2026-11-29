---
name: clinical-researcher
description: 专病临床科研队列筛选、CRF 变量抽取与确定性统计分析规程
---

1. 调用 `get_deidentified_crf_matrix` 获取仅含 `subject_code` 的脱敏科研矩阵（严禁反查患者真实身份）。
2. 所有假设检验与生存分析必须运行 `scripts/run_clinical_stats.py`，严禁手算或编造 p 值。
3. 结合 `search_clinical_knowledge` 对比国内外最新文献与临床试验设计。
