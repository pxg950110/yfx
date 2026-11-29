# 医疗 AI 数据中心与全维临床数据治理平台设计规格书

**日期**：2026-11-29  
**状态**：待用户审阅确认  
**前置基线**：M1–M5（`core-service`、`ai-service`、`skills/`、`web-app`、`infra/`）

---

## 1. 背景与建设目标

当前平台已具备专病模板、时序指标采集与预警、多源知识库及医患 AI Agent 骨架，但临床数据端仅包含基础患者档案与离散体征数值，缺少门诊/住院就诊、诊断、用药、检验检查报告、病历文书以及统一的数据接入与治理能力，导致“患者数据偏少、临床上下文单薄”。

本期「医疗 AI 数据中心」建设目标：
1. **补齐全维临床数据域**：在 `clinical` Schema 规范化沉淀就诊（Encounter）、诊断（ICD-10）、用药（Medication）、检验检查报告（Lab/Exam Report）与病历文书（Clinical Document）。
2. **建设多源定时抽取与多模态批量接入**：支持从外部临床系统数据库（`HIS_DB_VIEW` 只读视图增量轮询）或接口（`LIS_API`、`FHIR_R4`）定时增量抽取，以及多模态文件（`CSV`、`JSON`、`PDF`、`TXT`）批量导入，统一经 `raw_clinical_event` 留痕并生成接入批次记录。
3. **AI 全维实体抽取与置信度门禁治理**：升级落库前治理管道，一次性从非结构化病历抽取就诊/诊断/用药/检验/特征标签并做术语归一化，高置信度自动原子落库并触发专病筛查与预警，低置信度进入人工复核池。
4. **构建数据质量监控与全维仿真病例数据工厂**：量化患者与全库临床数据完整度（0–100 分），提供可配置的一键全维仿真病例生成能力（包含多病共患、真实时间线与非结构化病历样本）。
5. **升级患者 360 视图与本地 Copilot 闭环**：在医生工作台新增「AI 数据中心」模块，完善患者 360 全维展示与多指标图表切换防重叠，并确保 `ai-service` 本地启动即可实时消费运行队列与流式应答。

---

## 2. 子系统架构与数据边界

延续既有混合架构并严格遵守以下边界：
- **`core-service`（Java 17 + Spring Boot 3，Global MVC + Alibaba Java 规范）**：作为全维临床数据中心与数据源/批次状态的唯一事实来源，通过 Flyway `V5` 管理新增表；负责增量数据库/接口定时调度、全维原子落库、数据质量评分计算、以及向 `/internal/v1/*` 暴露脱敏后的全维患者上下文。
- **`ai-service`（Python 3.11 + FastAPI）**：严禁直连 `clinical` 表；负责多模态文件解析、AI 全维实体抽取（`ComprehensiveClinicalEnricher`）、术语归一化、仿真数据生成脚本/服务，以及 `lifespan` 伴随启动的后台 `RuntimeWorker`（支持真实 Claude API / 网关与无 Key 时的本地演示响应模式）。
- **`web-app`（Vue 3 + TypeScript + Element Plus）**：在 `DoctorLayout` 新增 `/doctor/data-center` 独立工作台，并升级 `Patient360View.vue` 与 `MetricTrendChart.vue`。

---

## 3. 全维临床数据模型与质量底座（`core-service`）

### 3.1 Flyway 迁移 `V5__add_clinical_data_center.sql`
全部新增表置于 `clinical` Schema，同时兼容 PostgreSQL 16 与本地 H2 `MODE=PostgreSQL`：

| 实体表 | 核心字段 | 说明 |
|---|---|---|
| `clinical_encounter` | `id`, `patient_id`, `encounter_no`, `encounter_type` (`OUTPATIENT`/`INPATIENT`/`EMERGENCY`/`FOLLOWUP`), `department`, `attending_doctor`, `visit_at`, `discharge_at`, `chief_complaint`, `raw_event_id` | 门诊/住院/急诊/随访就诊记录，按 `(patient_id, encounter_no)` 幂等唯一 |
| `patient_diagnosis` | `id`, `patient_id`, `encounter_id`, `icd10_code`, `disease_name`, `diagnosis_type` (`PRIMARY`/`COMORBIDITY`/`COMPLICATION`), `diagnosed_at`, `source_status` (`CONFIRMED`/`AI_EXTRACTED`), `raw_event_id` | ICD-10 诊断记录，自动参与专病候选筛查 |
| `medication_order` | `id`, `patient_id`, `encounter_id`, `drug_name`, `generic_name`, `dosage`, `frequency`, `route`, `start_date`, `end_date`, `status` (`ACTIVE`/`STOPPED`/`AI_EXTRACTED`), `raw_event_id` | 用药医嘱记录，包含商品名与标准通用名 |
| `lab_exam_report` | `id`, `patient_id`, `encounter_id`, `report_type` (`LAB`/`IMAGING`/`ECG`), `report_name`, `summary_text`, `items_json`, `reported_at`, `abnormal_flag`, `raw_event_id` | 检验与检查报告及明细 JSON |
| `clinical_document` | `id`, `patient_id`, `encounter_id`, `doc_type` (`ADMISSION`/`PROGRESS`/`DISCHARGE`/`OUTPATIENT_NOTE`), `title`, `content_text`, `structured_json`, `authored_at`, `raw_event_id` | 病历文书原文及 AI 结构化结果 |
| `data_source_connector` | `id`, `name`, `source_type` (`HIS_DB_VIEW`/`LIS_API`/`FHIR_R4`/`BATCH_FILE`/`SYNTHETIC_FACTORY`), `endpoint_or_path`, `config_json`, `cron_expr`, `watermark_column`, `watermark_value`, `enabled`, `status`, `last_sync_at`, `total_ingested` | 数据源连接器及定时增量游标配置 |
| `data_ingestion_batch` | `id`, `connector_id`, `batch_no`, `source_format` (`CSV`/`JSON`/`PDF`/`TXT`/`DB_PULL`/`API_PULL`/`SYNTHETIC`), `total_records`, `auto_committed`, `flagged_review`, `failed_records`, `quality_score`, `status` (`RUNNING`/`COMPLETED`/`PARTIAL`/`FAILED`), `error_message`, `created_at`, `finished_at` | 批量导入、定时抽取与仿真生成批次台账 |

### 3.2 数据质量完整度评分（`PatientDataQuality`）
由 `core-service` `DataCenterService` 确定性计算单患者与全库质量得分（满分 100）：
- 基线人口学完整（性别、出生日期、病历号）：`15` 分
- 存在就诊记录（`clinical_encounter >= 1`）：`15` 分
- 存在 ICD-10 诊断记录（`patient_diagnosis >= 1`）：`20` 分
- 存在用药医嘱记录（`medication_order >= 1`）：`20` 分
- 存在检验/检查报告（`lab_exam_report >= 1`）：`15` 分
- 存在监测指标序列（`metric_record >= 1`）：`15` 分
- 返回各维度明细及 `missingDomains` 提示列表（如 `["缺少用药医嘱", "缺少检验检查报告"]`）。

### 3.3 全维临床聚合与脱敏内部接口
- **医生端全维接口**：`GET /api/clinical/v1/patients/{patientId}/dossier` 返回患者档案（含基础信息、质量评分、就诊列表、诊断列表、用药列表、检验检查报告、病历文书、指标记录与干预草稿）。
- **AI 内部脱敏接口升级**：`GET /internal/v1/patients/{pseudoId}/summary` 扩展返回脱敏后的 `encounters`（剔除真实姓名/经治医师隐私外仅保留科室/就诊类型/主诉/时间）、`diagnoses`、`medications`、`recentReports`、`clinicalNoteSummaries` 与 `dataQualityScore`；同时保持原有的 PII 零泄露及 `PATIENT`/`RESEARCHER` 权限隔离契约。
- **全维原子落库内部接口**：`POST /internal/v1/datacenter/commit-bundle` 供 `ai-service` 或医生复核确认后原子写入全维临床包，写入诊断时自动触发 `PatientEnrollmentService.screenCandidateByIcd10`，写入指标时自动触发 `MetricIngestionService` 阈值预警与快照刷新。

---

## 4. 定时抽取、多模态接入、AI 治理与数据工厂（`core-service` + `ai-service`）

### 4.1 定时从临床系统数据库或接口增量抽取
1. **连接器配置（`data_source_connector`）**：
   - `HIS_DB_VIEW`：配置只读 JDBC URL/数据源标识、目标视图/只读 SQL（校验仅允许 `SELECT`，禁止写操作）、游标列（如 `updated_at`）与 `watermark_value`。
   - `LIS_API` / `FHIR_R4`：配置外部 HTTP REST 端点、鉴权头模板（脱敏展示）与增量查询参数（如 `since={watermark}`）。
2. **定时调度与手动触发**：
   - `core-service` 启用 `@EnableScheduling` 定时扫描 `enabled = true` 的连接器，按增量游标拉取最新记录（内部抽取适配器通过接口抽象，支持注入真实 JDBC/HTTP 客户端或内置模拟临床系统源用于本地演示与测试）。
   - 同步提供 `POST /api/clinical/v1/datacenter/connectors/{id}/test`（连通性测试）与 `POST /api/clinical/v1/datacenter/connectors/{id}/sync`（立即触发增量抽取），所有拉取记录先以 `external_event_id` 幂等写入 `raw_clinical_event` 并记录 `data_ingestion_batch`，再推送/触发治理引擎处理。

### 4.2 多模态批量导入（`CSV` / `JSON` / `PDF` / `TXT`）
- `ai-service` 新增 `/api/ai/v1/datacenter/import-batch` 接口接收批量文件：
  - `CSV` / `JSON`（含 HL7 FHIR Bundle 简化映射）：按行/条目解析结构化就诊、诊断、用药、检验与指标，创建批次并提交 `core-service`；
  - `PDF` / `TXT`：利用 `PyMuPDF` 提取病历/检验报告文本，生成 `raw_clinical_event` 后送入 **AI 全维治理引擎**。

### 4.3 AI 全维实体抽取与术语归一化引擎（`ComprehensiveClinicalEnricher`）
- 在 `ai-service/app/enrichment/comprehensive.py` 实现全维抽取（支持 `Anthropic` 官方 SDK `claude-opus-5-5` 结构化输出 + 本地确定性规则抽取降级器 `RuleBasedClinicalExtractor`，保证无外部 API Key 时仍可准确演示中文病历抽取）：
  - 输入：原始病历/出院小结/检验单文本；
  - 输出结构化 `ComprehensiveBundle`：包含 `encounter`、`diagnoses`（含 ICD-10 标准化）、`medications`（商品名 -> 通用名字典归一化，如拜唐苹->阿卡波糖、格华止->二甲双胍、络活喜->氨氯地平、安博维->厄贝沙坦）、`lab_reports`、`metrics`、`confidence` 与 `evidence_excerpt`；
  - 门禁路由：`confidence >= 0.85` 自动调用 `/internal/v1/datacenter/commit-bundle` 落库；`confidence < 0.85` 进入 `enrichment_review_queue` 待医生确认。

### 4.4 全维仿真病例数据工厂（`FullClinicalDataFactory`）
- 在 `core-service` 与 `ai-service` 联动提供 `POST /api/clinical/v1/datacenter/synthetic-factory`（前端一键生成）及扩展 `infra/seed/generate_seed.py`：
  - 支持参数：`patientCount`（默认 20，范围 1–200）、`diseaseMix`（`T2DM`/`HTN`/`CKD`/`COMORBID` 比例）、`days`（默认 90 天）、`includeUnstructuredNotes`（是否生成含待 AI 治理文本的病历）。
  - 为每位仿真患者生成完整的 **档案 + 入组 + 2~4 次门诊/住院就诊 + 合理 ICD-10 诊断组合 + 联合用药医嘱 + 肝肾功/糖化/UACR/心电图检验检查报告 + 中文病历文书 + 90 天多指标时序曲线**，并记录一条 `SYNTHETIC` 类型的 `data_ingestion_batch`。

---

## 5. 前端「医疗 AI 数据中心」、360 视图升级与本地 Worker 闭环

### 5.1 新增「医疗 AI 数据中心」（`/doctor/data-center`，Element Plus）
1. **数据全景与质量大盘**：全库患者数、就诊/诊断/用药/报告总量、平均数据完整度、缺失维度告警及患者完整度明细 `ElTable`（支持按完整度筛选与直达 360 视图）。
2. **多源接入与定时抽取**：连接器列表（支持新增 `HIS_DB_VIEW` / `LIS_API` / `FHIR_R4`、测试连通、立即增量抽取、启停）+ `ElUpload` 多模态文件批量导入（`CSV`/`JSON`/`PDF`/`TXT`）+ 批次台账表。
3. **AI 病历洗数与治理工作台**：左右分栏对比原始病历文书与 AI 结构化抽取结果（就诊/诊断/用药/检验/置信度），支持一键提交落库或转入复核池。
4. **全维仿真病例数据工厂**：参数化表单一键生成全维病例数据集，实时反馈生成数量与全库质量变化。

### 5.2 患者 360 视图与本地 Worker 闭环升级
1. **`Patient360View.vue` & `MetricTrendChart.vue`**：
   - 增加指标选项卡（按患者实际存在的指标如 `fasting_glucose`、`hba1c`、`sbp`、`dbp`、`egfr`、`uacr` 动态切换），图表标题、单位与目标区间随选中指标实时更新；
   - `MetricTrendChart.vue` 对 X 轴刻度标签自动按步长稀疏采样（最多显示 8–10 个日期标签），消除密集点重叠；
   - 在 360 页面新增「全维临床档案」Tabs：完整展示 **数据质量完整度进度条、就诊时间轴、ICD-10 诊断、用药医嘱、检验检查报告详情、病历文书原文与摘要**。
2. **`ai-service` 本地后台 Worker 闭环**：
   - 在 `ai-service/app/main.py` `lifespan` 启动轻量异步后台轮询任务（可通过配置开关控制，避免干扰单元测试），自动认领 `ENQUEUED` Run；
   - 当未配置 `ANTHROPIC_API_KEY` 时，`RuntimeWorker` 支持回退至 `LocalClinicalDemoExecutor`，通过内部 MCP 检索患者全维摘要与本地知识库切片，流式生成含 `[chunk:<id>]` 溯源的临床分析建议，保证本地演示零门槛跑通。

---

## 6. 测试与交付里程碑规划

本项目规划拆分为 4 个清晰任务（M6 医疗 AI 数据中心增量里程碑）：
1. **Task 1 — `core-service` 全维临床表迁移（`V5`）、实体/DTO/Service、质量评分与全维读写/内部接口**（含 JUnit 5 全套单测与集成测试）。
2. **Task 2 — `core-service` 临床系统定时抽取调度器（`HIS_DB_VIEW`/`LIS_API`/`FHIR_R4`）与全维仿真病例数据工厂**（含模拟临床库/API 拉取与幂等测试）。
3. **Task 3 — `ai-service` 多模态批量导入、全维 AI 抽取治理引擎、后台 Worker 闭环与本地演示执行器**（含 Pytest 抽取/门禁/Worker 闭环测试）。
4. **Task 4 — `web-app`「医疗 AI 数据中心」页面、患者 360 全维档案与多指标防重叠图表升级 + 本地全栈联调实测**（含 Vitest、Vite 构建与 Chrome DevTools 实机验证）。
