# 专病管理 AI Agent 平台系统设计规格书

**日期**：2026-11-28  
**状态**：待用户审阅确认  
**目标定位**：医患协同双端专病管理平台（多专病可配置架构，首期落地慢性代谢疾病：2型糖尿病 `T2DM`、原发性高血压 `HTN`）

---

## 1. 设计目标与核心架构原则

本平台旨在将“多源患者临床数据接入与专病化加工”、“权威指南与 PubMed 等多源最新知识库（含 AI 自动审核与归纳）”以及“医患协同 AI Agent 决策与随访助手”融为一体。

### 1.1 核心架构原则
1. **临床事实与 AI 推理解耦**：`core-service`（Java Spring Boot 3）作为患者正式档案、专病配置与预警规则的唯一事实来源；`ai-service`（Python FastAPI）负责数据二次加工推理、知识管线与 Agent 运行时，**严禁直连 `clinical` 数据库表**，所有临床数据读写统一通过内部鉴权 API / MCP Server 完成。
2. **多专病模板化与 Skill 化**：专病差异不写死在业务代码中，而是由“数据库结构化配置模板（`disease_template` + `metric_definition` + `followup_plan_template`）”与“Agent 可加载专病技能包（`skills/<disease>/SKILL.md` + 确定性计算脚本）”共同驱动。
3. **Multica-style Agent Runtime**：参考 [Multica](https://github.com/multica-ai/multica) 的控制面与执行面分离设计，在 `ai-service` 内自建轻量 **Run 状态机 + 本地 Worker/Daemon + 沙箱工作区 + MCP 权限隔离**，底层以 **Claude Code Agent** 为核心执行引擎，并通过协议转换网关支持云端模型与院内私有化模型无缝切换。
4. **医疗安全与数据可信底线（Safety & Provenance by Design）**：
   - 原始临床报文先留痕，经 Agent 二次加工后必须携带原始依据定位（`raw_event_id`）与置信度；高置信度标准映射自动落库，临床推断或歧义数据进入复核池由医护确认。
   - 医患知识与工具物理隔离（患者端无法触及医生级指南与处方/草稿写入工具）。
   - 前置确定性红线拦截（危急值与高危症状不经过模型自由发挥，直接触发急救提示与医生告警）。
   - 临床干预草稿化（Agent 仅生成 `intervention_draft`，必须经医生审核签发后才对患者生效）。
   - 强制循证溯源（医学知识回答必须携带内部 `chunk_id` 与指南章节/PMID/官方发布源）。

---

## 2. 总体工程布局与基础设施

### 2.1 Monorepo 目录结构

```text
yfx/
├── core-service/                # Java 17 + Spring Boot 3 + Flyway（临床核心业务服务）
│   ├── src/main/java/com/yfx/clinical/
│   │   ├── ingestion/           # 多源数据接入（HIS/LIS/FHIR/文件/硬件Webhook）、原始报文留痕、复核池
│   │   ├── disease/             # 专病模板、指标编码映射与单位换算、随访计划模板
│   │   ├── patient/             # 患者档案、待纳管筛查队列、专病入组、特征快照
│   │   ├── metric/              # 时序指标主表、同步规则预警引擎
│   │   ├── intervention/        # AI 干预草稿箱与医生审核签发流转
│   │   ├── research/            # 专病科研项目、纳排筛选引擎、CRF 模板与访视窗对齐、脱敏导出审计
│   │   └── internal/            # 面向 ai-service/MCP 的内部鉴权接口与审计日志
│   └── src/main/resources/db/migration/
├── ai-service/                  # Python 3.11 + FastAPI（数据加工 + 知识管线 + Agent Runtime + MCP）
│   ├── app/
│   │   ├── enrichment/          # 落库前 Clinical Data Enrichment Agent 调度与置信度校验
│   │   ├── knowledge/           # 多源采集连接器（PubMed/PMC/RSS/URL/监听目录）、文档解析切片、混合检索
│   │   ├── curation/            # Knowledge Curation Agent 调度与新旧冲突检测
│   │   ├── research/            # 科研队列自然语言纳排翻译、CRF 自动填报与统计脚本调度
│   │   ├── runtime/             # Multica-style Run 状态机、Worker、沙箱工作区管理
│   │   ├── mcp_servers/         # clinical-mcp、knowledge-mcp 与 research-mcp（角色权限隔离）
│   │   ├── guardrails/          # 红线词/危急值前置拦截器、引用校验器
│   │   └── gateway/             # 模型路由与协议转换网关适配（Claude / OpenAI-compat / Ollama）
│   └── tests/
├── skills/                      # 专病与通用 Agent Skill 仓库（SKILL.md + 脚本 + 参考资料）
│   ├── disease-t2dm/            # 2型糖尿病专病 Skill（含血糖波动/TIR 计算、数据加工与随访规程）
│   ├── disease-htn/             # 原发性高血压专病 Skill（含血压负荷/晨峰评估、数据加工与随访规程）
│   ├── data-enricher/           # 通用落库前临床数据抽取、单位消歧与专病特征标注 Skill
│   ├── knowledge-curator/       # 多源文献初筛、PICO 归纳、新旧冲突比对 Skill
│   ├── clinical-researcher/     # 专病科研纳排、CRF 变量抽取、确定性统计脚本（Table 1/假设检验/生存分析）
│   └── patient-companion/       # 患者端打卡抽取与安全患教 Skill
├── web-app/                     # Vue 3 + TypeScript + Vite（医生工作台 + 患者随访端）
├── infra/                       # docker-compose.yml、Nginx 网关、数据库初始化脚本
│   └── seed/                    # 开发/演示仿真专病患者与 90 天指标生成脚本
└── docs/
```

### 2.2 基础设施与数据 Schema 隔离
- **PostgreSQL 16 + pgvector**：单一数据库实例，通过 Schema 逻辑隔离：
  - `clinical` Schema（由 Java Flyway 管理）：原始接入报文、编码映射字典、待复核加工记录、患者档案、专病配置、时序指标、专病特征快照、预警单、干预草稿、**科研项目/CRF 与审计**、内部审计。
  - `knowledge` Schema（由 Python Alembic 管理）：多源采集连接器配置、同步任务记录、知识文档（含 `authority_tier` 权威分级）、切片向量（HNSW 索引 + `tsvector` 全文检索）、文献审核记录、知识冲突关系。
  - `agent` Schema（由 Python Alembic 管理）：`agent_run` 执行记录、`agent_run_event` 流式轨迹、`agent_session` 对话会话。
- **Redis 7**：Run 任务队列（按优先级拆分为实时交互队列与后台数据/知识加工队列）、Worker 分布式锁、SSE 事件流缓冲与频率控制。
- **Nginx**：统一入口反向代理，`/api/clinical/*` 路由至 `core-service`，`/api/ai/*` 与 SSE 流路由至 `ai-service`，前端静态资源由 `/` 承载。

---

## 3. 子系统一：患者数据接入、落库前加工与专病核心服务（`core-service` + `enrichment`）

### 3.1 患者数据全链路架构：采集 -> 留痕 -> Agent 二次加工 -> 落库 -> 专病物化

```text
[1. 四条数据接入通道]
  ├─ HIS/LIS/EMR 中间库或 HL7 FHIR 推送/轮询
  ├─ 历史病历/检验单批量上传（PDF/Excel/CSV）
  ├─ 患者端打卡（表单 / 对话抽取 / 居家硬件 Webhook）
  └─ 医护工作台随访录入 & infra/seed 仿真生成器
         │
         ▼
[2. 原始报文留痕] ──▶ clinical.raw_clinical_event（原封不动存原始结构/文本，幂等键防重）
         │
         ▼
[3. 落库前二次加工] ──▶ Clinical Data Enrichment Agent（挂载 data-enricher + 专病 Skill）
  │  • 非结构化抽取：从病历/检验单提取空腹/餐后血糖、血压体位、用药方案、并发症线索
  │  • 编码与单位消歧：识别机构别名（FBG/GLU0）、纠偏可疑单位（如 mg/dL 误录为 mmol/L）
  │  • 专病特征衍生：标注“黎明现象疑似”“清晨高血压风险”“危险分层建议”等专病标签
         │
         ├── 高置信度结构化结果 ──▶ 自动写入 formal 表（metric_record / baseline_tags）
         └── 低置信度/临床推断/歧义修正 ──▶ clinical.enrichment_review_queue（医护一键确认后落库）
         │
         ▼
[4. 专病纳管与画像物化]
  ├─ 自动筛查候选队列：命中 ICD-10（E11.*/I10）或异常指标 -> 生成待纳管候选单，医生确认入组
  ├─ 同步预警引擎：metric_record 落库瞬间触发规则引擎生成 WARNING / CRITICAL 预警单
  └─ 专病特征快照：计算并更新 disease_feature_snapshot（7/30/90天均值、TIR、CV、未打卡天数）
```

### 3.2 多专病配置与接入字典模型
| 实体表 | 核心字段 | 说明 |
|---|---|---|
| `disease_template` | `id`, `code` (`T2DM`/`HTN`), `name`, `version`, `skill_key`, `screening_rules_json`, `status` | 专病主模板，定义关联 Skill 及自动纳管筛查规则（如 ICD-10 / 关键指标阈值） |
| `metric_definition` | `id`, `disease_id`, `code`, `name`, `unit`, `normal_min`, `normal_max`, `warn_low`, `warn_high`, `critical_low`, `critical_high`, `trend_rule_json` | 定义专病标准监测指标与分级预警阈值（单次危急值 + 连续 N 次超标） |
| `metric_code_mapping` | `id`, `source_system`, `external_code`, `external_name`, `standard_metric_code`, `source_unit`, `conversion_factor` | 机构/设备检验编码与单位自动换算映射表 |
| `followup_plan_template` | `id`, `disease_id`, `plan_name`, `schedule_rules_json`, `check_items_json` | 入组后的默认随访周期、打卡频率与复查项目 |

### 3.3 数据留痕、加工与患者专病核心模型
| 实体表 | 核心字段 | 说明 |
|---|---|---|
| `raw_clinical_event` | `id`, `source_system`, `external_event_id`, `patient_ref`, `event_type` (`LAB`/`EMR`/`SELF_REPORT`/`DEVICE`), `payload_json`, `raw_text`, `process_status`, `received_at` | 原始接入事件不可变留痕表，支持溯源与异常重跑 |
| `enrichment_review_queue` | `id`, `raw_event_id`, `patient_id`, `disease_code`, `proposed_payload_json`, `inferred_tags_json`, `confidence`, `evidence_excerpt`, `review_status` (`PENDING`/`ACCEPTED`/`REJECTED`), `reviewed_by` | 存放 Agent 二次加工中置信度不足、单位纠偏或涉及并发症/分期推断的候选记录，经医护确认后写入正式表 |
| `patient_profile` | `id`, `patient_no`, `patient_pseudo_id`, `name`, `gender`, `birth_date`, `phone_masked`, `baseline_json` | 患者基础档案；`patient_pseudo_id` 用于对 AI 服务脱敏暴露 |
| `patient_enrollment` | `id`, `patient_id`, `disease_id`, `doctor_id`, `custom_targets_json`, `screening_status` (`CANDIDATE`/`ACTIVE`/`DISCHARGED`), `enrolled_at` | 患者专病入组状态（支持自动筛查出的 `CANDIDATE` 候选纳管态）及个性化目标覆盖 |
| `metric_record` | `id`, `patient_id`, `disease_id`, `raw_event_id`, `metric_code`, `value_num`, `unit`, `context_tags_json`, `measured_at`, `source`, `processed_by` (`RULE`/`AGENT`/`MANUAL`) | 专病标准化时序指标主表，带餐别/体位等专病上下文标签与幂等去重约束 |
| `disease_feature_snapshot` | `id`, `patient_id`, `disease_id`, `window_days`, `metrics_summary_json`, `derived_tags_json`, `risk_level`, `computed_at` | 物化的专病纵向特征快照（如 TIR、血糖变异系数、血压达标率、风险分级），供 360 视图与 Agent 快速读取 |
| `alert_event` | `id`, `patient_id`, `disease_id`, `metric_record_id`, `severity` (`WARNING`/`CRITICAL`), `rule_code`, `message`, `status` (`PENDING`/`ACKNOWLEDGED`/`RESOLVED`), `handled_by`, `handled_at` | 正式指标落库瞬间由确定性规则引擎生成 |
| `intervention_draft` | `id`, `patient_id`, `disease_id`, `source_run_id`, `draft_type` (`FOLLOWUP`/`MEDICATION_REVIEW`/`LAB_CHECK`/`EDUCATION`), `content_json`, `citations_json`, `status` (`DRAFT`/`APPROVED`/`REJECTED`), `reviewed_by`, `reviewed_at` | AI 生成的临床建议草稿，医生审核通过后转为对患者可见的正式随访任务 |

### 3.4 内部鉴权与脱敏契约
- `core-service` 暴露 `/internal/v1/*` 给 `ai-service` 的 Enrichment 模块与 MCP Server 调用，校验 `X-Internal-Service-Token`、`X-Actor-Role`（`DOCTOR` / `PATIENT` / `SYSTEM`）和 `X-Actor-Id`。
- 所有返回给 `ai-service` 的患者数据默认剥离真实姓名、身份证号与手机号，仅透传 `patient_pseudo_id`、脱敏年龄段/性别与临床数据。
- 当 `X-Actor-Role = PATIENT` 时，强制校验仅可访问本人记录，禁止读取医生内部备注或审核状态为 `DRAFT` 的草稿。

---

## 4. 子系统二：多源专病知识管线与自动审核归纳（`ai-service/knowledge` & `curation`）

### 4.1 多源知识采集连接器（`knowledge_connectors`）
除 PubMed 外，平台内置四类知识采集连接器，全面覆盖国际前沿文献、官方权威指南与国内专科规范：

1. **学术文献与全文源（`pubmed_pmc_connector`）**：
   - 通过 NCBI E-utilities（`esearch` + `efetch` XML）按专病 MeSH 检索式增量拉取 PMID、DOI、标题、期刊、出版日期与英文摘要；
   - 对开放获取（PMC Open Access）文章自动拉取全文 XML，补充方法学与亚组结局细节。
2. **国际权威指南官网与 RSS 监测器（`rss_web_watcher`）**：
   - 按专病配置重点学会/机构发布源（如 WHO、ADA Standards of Care、ESC/AHA、KDIGO 等）；
   - 定时监测 RSS 或发布页变更，抓取新发布指南的 HTML 正文或 PDF 下载入库，触发更新审核流程。
3. **临床试验与药监动态源（`trial_regulatory_connector`）**：
   - 对接 ClinicalTrials.gov / 中国临床试验注册中心（ChiCTR）公开检索接口，定期跟踪专病 III 期临床试验与新获批疗法；
   - 监测国家卫健委诊疗规范/临床路径公开页面及 NMPA/FDA 药品说明书安全性更新公告。
4. **中文指南与院内知识导入通道（解决版权与非公开渠道限制）**：
   - **工作台批量上传 + 服务端监听目录（Watch Folder）**：支持将国内学会发布或合法订阅获取的 `PDF`、`DOCX`、`Markdown`、`TXT` 指南批量导入，自动保留层级目录与表格结构。
   - **指定 URL 一键采集**：医护/管理员粘贴在线指南网页或 PDF 链接，由后端安全拉取并转入审核流程。
   - **院内结构化知识模板导入**：提供标准 Excel/Markdown 导入模板，快速导入医院自建的《专病随访话术》《患教问答库》《本地用药路径》。

### 4.2 权威度分级（`authority_tier`）与切片元数据
- 所有文档入库时强制标注权威层级与受众边界：
  - **Tier 1（一级权威规范）**：国家卫健委诊疗方案、中华医学会 / ADA / ESC 等正式发布的临床指南；
  - **Tier 2（二级循证证据）**：权威专家共识、高质量 Meta 分析 / III 期 RCT、药品官方说明书；
  - **Tier 3（三级参考资料）**：一般单篇文献、在研临床试验动态、院内自建患教材料。
- 元数据字段：`disease_code`、`doc_type`（`GUIDELINE`/`CONSENSUS`/`LITERATURE`/`TRIAL`/`REGULATORY`/`PATIENT_EDUCATION`）、`authority_tier`（1/2/3）、`evidence_level`、`publish_year`、`audience_scope`（`DOCTOR_ONLY`/`PATIENT_FRIENDLY`/`BOTH`）、`source_url`/`pmid`/`doi`。
- 文档解析器（`PyMuPDF` + `python-docx`）按章节标题树切分 500–800 tokens 语义块（重叠 80 tokens），完整保留 `section_path` 与页码。

### 4.3 Knowledge Curation Agent（自动审核、归纳与冲突裁决）
所有新采集的文献、指南更新或外部导入文档，均由基于 `skills/knowledge-curator/` 的 **Curation Agent Run** 进行自动化加工：

```text
[多源采集内容（PubMed/PMC / 指南官网 / 上传文档）]
      │
      ▼
(1) Auto-Triage 初筛 ──▶ REJECTED（非目标专病/动物实验/低价值）──▶ 归档日志
      │
      ├─▶ NEEDS_REVIEW（预印本/样本小/相关性存疑）──▶ 暂存待审池（status=PENDING_REVIEW）
      │
      ▼ AUTO_PASS（权威指南/RCT/Meta/重要规范）
(2) Clinical Synthesis 结构化归纳
      │  • 抽取 PICO（人群/干预/对照/结局）、证据等级、推荐强度
      │  • 提取关键数值变化（如新控制目标、用药适应证/禁忌）
      │  • 双视角生成：doctor_summary（专业临床要点） + patient_summary（通俗科普要点）
      │  • 保留完整 PMID / DOI / 官方链接 / 原始摘要
      ▼
(3) Conflict Check 新旧知识冲突检测与权威裁决
      │  • 检索库内同 disease_code + 同主题的 ACTIVE 切片做语义比对
      │  • 同级或更高 Tier 新指南推翻旧版 -> 标记建议将旧版置为 SUPERSEDED，待医生确认
      │  • Tier 2/3 新文献与 Tier 1 现行指南存在差异 -> 仅标记为“前沿进展提醒”，严禁自动覆盖 Tier 1 指南
      ▼
(4) 向量化与索引入库（ACTIVE 或 PENDING_CONFIRM）
```

### 4.4 混合检索（Hybrid Retrieval）
- 检索强制过滤 `status = 'ACTIVE'`、`disease_code` 以及调用方允许的 `audience_scope`（患者端仅限 `PATIENT_FRIENDLY` 与 `BOTH`）。
- 融合 **PostgreSQL `tsvector` BM25 关键词检索** 与 **pgvector HNSW 余弦相似度检索**（RRF 倒数排名融合），叠加 `authority_tier`、`publish_year` 与 `evidence_level` 加权排序输出 Top-K 切片，附带完整来源引用对象。

---

## 5. 子系统三：专病科研引擎（`core-service/research` + `ai-service/research`）

依托已清洗落库的标准化专病数据与多源知识库，为临床医生/研究者提供**真实世界研究（RWS）队列构建、CRF 自动填报、确定性统计分析与科研文献辅助**能力，实现“日常专病管理即科研数据沉淀”。

### 5.1 科研合规与隐私保护前置门禁
- **项目与伦理登记**：创建科研项目（`research_project`）需绑定目标专病 `disease_code`、主要研究者与伦理审批编号（`irb_approval_no`），所有队列筛选与导出均记录完整审计日志（`research_audit_log`）。
- **不可逆科研脱敏**：进入科研视图与导出数据集的记录，由 `core-service` 统一执行**项目级二次去标识化**：剥离姓名、证件号、电话、精确出生日期（转为年龄/年龄段）、院内就诊号，映射为仅在当前科研项目内有效的 `subject_code`（如 `SUBJ-0001`），日期字段可选偏移脱敏（保留相对访视时间差）。

### 5.2 核心科研能力与数据模型
1. **自然语言 & 可视化队列纳排筛选（Cohort Screening）**：
   - 支持医生用自然语言描述研究设想（如“筛选 2025 年后入组 `T2DM`、基线 `HbA1c >= 8.0%`、合并高血压且近 90 天有至少 3 次空腹血糖记录的 40–75 岁患者”）。
   - **Research Copilot Agent**（挂载 `skills/clinical-researcher/`）将自然语言转为强类型纳排规则树（`criteria_json`），由 `core-service` 确定性执行筛选，返回命中样本量、排除原因漏斗图与分组基线对比（Table 1）。
2. **专病 CRF 变量模板与随访访视窗自动填报（Auto-CRF & Visit Alignment）**：
   - 专病模板扩展 `research_crf_template`，定义科研专用变量集（人口学、基线合并症、用药暴露、实验室终点、不良/终点事件）及标准访视时间窗（如 `Baseline`、`M3 (±15d)`、`M6 (±30d)`、`M12 (±30d)`）。
   - 系统自动将患者纵向 `metric_record` 与 `disease_feature_snapshot` 对齐到各访视窗；对存在缺失的变量，可触发后台 Run 从该受试者的脱敏病历/原始事件摘要中抽取候选值并标记为 `AI_EXTRACTED`（附原文依据摘录，医生复核确认或作为数据质疑 Query 处理）。
3. **确定性统计分析与科研图表（Zero-Hallucination Statistics）**：
   - **严禁 LLM 心算或编造 p 值 / HR / 置信区间**。统计计算全部由 `skills/clinical-researcher/scripts/` 下的 Python 科学计算脚本（基于 `scipy`、`statsmodels`、`lifelines`）在隔离沙箱中对脱敏 CRF 矩阵执行：
     - **基线表生成（Table 1）**：正态性检验自动选择均值±标准差 / 中位数（IQR），组间比较自动匹配 t 检验 / Mann-Whitney U / 卡方 / Fisher 精确检验。
     - **纵向趋势与结局分析**：多访视窗指标变化分析、Logistic / Cox 比例风险回归、Kaplan-Meier 生存/终点事件曲线数据输出（供前端渲染图表）。
   - 支持导出脱敏标准化 `CSV` / `Excel`（含 CRF 数据字典说明书）。
4. **科研文献综述与试验设计辅助**：
   - 结合 `knowledge` 库的 PubMed/PMC 全文与 ClinicalTrials / ChiCTR 试验数据，一键生成某科研方向的《最新文献证据矩阵》、对比同类研究常用的纳排标准、主要终点与样本量参考。

### 5.3 科研核心数据表（`clinical` Schema 扩展）
| 实体表 | 核心字段 | 说明 |
|---|---|---|
| `research_project` | `id`, `title`, `disease_code`, `pi_doctor_id`, `irb_approval_no`, `study_type` (`COHORT`/`CROSS_SECTIONAL`/`RCT`), `criteria_json`, `status` | 科研项目主表与纳排规则定义 |
| `research_crf_template` | `id`, `project_id`, `disease_code`, `visit_windows_json`, `variables_schema_json` | 访视时间窗与科研变量元数据定义 |
| `research_subject` | `id`, `project_id`, `subject_code`, `patient_id` (受控映射), `group_arm`, `enrolled_at`, `inclusion_status` | 脱敏受试者映射与研究分组（如暴露组/对照组） |
| `research_crf_record` | `id`, `project_id`, `subject_id`, `visit_code`, `values_json`, `provenance_json`, `qc_status` (`AUTO_FILLED`/`QUERY`/`VERIFIED`) | 对齐访视窗后的结构化 CRF 记录，含数据来源溯源与质控状态 |
| `research_audit_log` | `id`, `project_id`, `actor_id`, `action` (`SCREEN`/`BUILD_CRF`/`RUN_STATS`/`EXPORT`), `params_json`, `created_at` | 科研全流程操作与数据导出审计日志 |

---

## 6. 子系统四：Multica-style Claude Code Agent Runtime（`ai-service/runtime` & `skills/`）

### 6.1 架构设计（参考 Multica）
在 `ai-service` 内实现控制面与执行面分离的四件套：

1. **Run 状态机与分级队列（`agent_run`）**：
   - 状态流转：`ENQUEUED -> CLAIMED -> RUNNING -> COMPLETED | FAILED | CANCELLED`。
   - 队列按优先级隔离：`interactive_queue`（医患实时对话）优先于 `background_queue`（数据落库前加工、PubMed/指南批量审核归纳、批量科研 CRF 填报），防止后台批量任务阻塞患者或医生实时问答。
2. **Worker / Daemon 与隔离沙箱**：
   - Worker 从 Redis 队列认领 Run，在临时隔离工作目录（`/tmp/yfx-runs/<run_id>/`）准备：
     - 挂载对应的 `SKILL.md` 及确定性计算脚本（只读挂载）；
     - 写入本次任务的脱敏最小上下文文件；
     - 生成本次 Run 专属的 **角色受限 MCP 配置文件**（`mcp_config.json`）。
   - 拉起 **Claude Code**（`claude -p ... --output-format stream-json --max-turns <N> --max-budget-usd <X> --mcp-config <path>`，或同等 Claude Agent SDK 封装），解析 `stream-json` 输出中的思考/工具调用/文本块，实时持久化到 `agent_run_event` 并经 Redis Pub/Sub 推送前端 SSE。
3. **专病 Skill 包规范（`skills/`）**：
   - 每个 `SKILL.md` 定义专病数据加工规则、临床评估步骤、科研 CRF 映射规则、必需工具调用顺序与结构化输出格式。
   - 确定性统计计算（如糖尿病 TIR 达标率、血糖变异系数 CV、高血压负荷，以及科研的 Table 1、t/卡方检验、Cox/KM 生存分析）全部交由 Skill 自带的 Python 脚本执行，杜绝大模型心算或编造统计数值。
4. **MCP 权限物理隔离**：
   - `clinical-mcp`、`knowledge-mcp` 与 `research-mcp` 按 Runtime Profile 暴露严格受限的工具子集：
     - **数据加工 Enricher Profile**：`get_raw_clinical_event`、`get_disease_metric_definitions`、`submit_enriched_clinical_data`、`flag_for_human_review`。**无权**访问其他患者档案或发送医嘱。
     - **医生 Copilot Profile**：`get_patient_summary`、`get_disease_feature_snapshot`、`get_metric_trends`、`get_active_alerts`、`search_clinical_knowledge(scope=ALL)`、`create_intervention_draft`。
     - **患者 Companion Profile**：`get_my_recent_metrics`、`propose_metric_record`、`search_patient_education(scope=PATIENT_ONLY)`、`escalate_to_doctor`。**物理不注入**任何写草稿或查 `DOCTOR_ONLY` 知识的工具。
     - **知识审核 Curator Profile**：`fetch_pending_knowledge_item`、`search_clinical_knowledge(scope=ALL)`、`submit_curation_result`、`report_knowledge_conflict`。
     - **科研助手 Researcher Profile**：`translate_and_preview_cohort`、`get_deidentified_crf_matrix`（仅含 `subject_code` 脱敏矩阵，无任何 PII）、`submit_crf_extraction_draft`、`search_clinical_knowledge(scope=ALL)`。**物理禁止**反查真实患者姓名/手机号或修改正式临床档案。

### 6.2 模型网关与私有化适配
- Claude Code 原生支持 Anthropic Messages API（主力临床推理、科研分析与知识归纳模型配置为 `claude-opus-5-5` 或 `claude-sonnet-5-5`，轻量分流任务配置 `claude-haiku-5-5`，启用自适应思考 `thinking: {type: "adaptive"}`）。
- 在 `ai-service/gateway/` 提供协议转换代理（兼容 OpenAI-compatible 接口的 DeepSeek、通义千问及院内私有化部署的 **vLLM / Ollama**）：通过设置环境变量 `ANTHROPIC_BASE_URL` 指向本地网关并配置模型映射表，即可在不改动 `skills/` 和 `runtime/` 代码的情况下平滑切换至内网大模型。
- Embedding 服务独立于对话模型配置，每条向量记录冗余存储 `embedding_model_id` 与维度，防止混合不同模型向量。

### 6.3 医疗安全前置护栏（Guardrails）
1. **Deterministic Pre-Check（前置红线检查）**：在创建或分发患者端 Run 之前，先经由规则与关键词分类器扫描输入内容及关联数值：
   - 若命中急救红线症状（如“意识模糊、昏迷、酮症呼吸、胸痛压榨感、剧烈头痛视物模糊”）或危急数值（如血糖 `< 3.0` 或 `> 16.7 mmol/L`、收缩压 `>= 180 mmHg`），**直接短路返回固定分级急救指引模板**，并同步调用 `core-service` 生成 `CRITICAL` 级 `alert_event` 推送医生工作台。
2. **Citation Grounding Check（引用溯源校验）**：后置校验回答中的引用 `chunk_id` 是否真实存在于本次 MCP 检索结果中，杜绝虚构 PMID、指南章节或官网出处。

---

## 7. 子系统五：医患协同 Web 前端（`web-app`）

基于 Vue 3 + TypeScript + Vite 构建单工程双工作区应用，通过登录角色路由隔离：

1. **医生工作台（`/doctor/*`）**
   - **患者队列、待纳管与复核中心**：
     - 展示在管专病队列与 `CRITICAL` / `WARNING` 预警单；
     - **自动筛查待纳管列表**：确认从 HIS/LIS 同步发现的潜在专病患者一键入组；
     - **AI 数据加工复核池**：审核低置信度/单位消歧/病历抽取的 `enrichment_review_queue` 记录，支持对比原始报文一键采纳或修正落库。
   - **患者专病 360 视图**：指标趋势图（含专病目标阴影带）、`disease_feature_snapshot` 纵向指标卡（如 TIR、达标率、风险标签）、AI 诊前摘要面板、**待审干预草稿箱（`intervention_draft`）**（支持医生编辑并签发给患者）。
   - **医生 AI 临床助手（Copilot 侧边抽屉）**：流式展示 Agent 的 `Run` 执行过程（加载了哪套专病 Skill、运行了哪些指标计算脚本、检索了哪条知识），医学论断附带可点击展开原文的引用徽章（含 `Tier` 权威标签与指南章节 / PMID / 官网链接）。
   - **多源知识与审核中心**：
     - 指南批量上传、监听目录状态、URL 一键采集、院内模板导入；
     - PubMed / 指南 RSS / 临床试验订阅源配置与手动触发同步；
     - **Knowledge Curation 审核台**：处理 `PENDING_REVIEW` 文献与新旧知识冲突（区分 Tier 1 更新替代 vs Tier 2/3 前沿进展提醒）。
   - **专病科研工作台（`/doctor/research/*`）**：
     - **科研项目与纳排筛选**：登记 IRB 批件号、自然语言/可视化构建纳排条件、实时查看入组漏斗图与分组样本量；
     - **智能 CRF 填报与质控（QC）**：自动对齐访视窗展示矩阵，高亮待核查的 `AI_EXTRACTED` 缺失字段（附原文依据，一键确认或标为 Query）；
     - **统计分析与脱敏导出**：运行预设统计检验并渲染 Table 1、组间差异图、KM 生存曲线，支持导出带数据字典的完全去标识化 CSV/Excel，以及基于 `knowledge` 库的《研究现状综述/同类试验对比》。
   - **专病模板与映射配置页**：维护 `disease_template`、`metric_definition`、`metric_code_mapping`（编码与单位换算）及关联 `SKILL.md` 状态。

2. **患者随访端（`/patient/*`，移动端优先响应式布局）**
   - **我的专病首页**：今日打卡任务、近期核心指标卡片、已签发的医生正式随访建议与复查提醒。
   - **快捷与自然语言打卡**：支持结构化表单录入或直接聊天输入（如“今早空腹血糖 7.8”），经抽取与单位校验后生成结构化确认卡片，**患者点击“确认提交”后**写入 `core-service`。
   - **安全随访对话**：流式科普问答（仅限科普知识库 + 本人近况）；触发红线时顶部常驻红色急救指引并提示已通知主管医生。

---

## 8. 测试与质量验证体系

| 层级 | 工具与方法 | 核心覆盖点 |
|---|---|---|
| `core-service` 单元测试 & 集成测试 | JUnit 5 + MockMvc + Testcontainers (PostgreSQL) | Flyway Schema 迁移、原始事件幂等留痕、编码映射与单位换算、多专病阈值覆盖计算、连续异常预警规则、内部接口越权拦截、`intervention_draft` 状态机流转、科研纳排引擎与不可逆脱敏导出校验 |
| `ai-service` 数据加工、科研脚本与护栏单测 | Pytest | 落库前非结构化文本抽取与单位消歧测试、低置信度强制入复核池断言、红线前置拦截器 100% 命中测试、确定性统计脚本（t 检验/卡方/KM 曲线）与 `scipy` 基准数值核对 |
| `ai-service` 多源知识与检索单测 | Pytest | PDF/DOCX/MD 章节切片、PubMed/PMC XML 与 RSS 抓取解析、权威度 `authority_tier` 排序加权、Tier 2/3 不得覆盖 Tier 1 冲突保护、患者检索绝对不返回 `DOCTOR_ONLY` 切片 |
| `ai-service` Runtime 测试 | Pytest + Recorded/Mock `stream-json` | `agent_run` 优先级队列与并发认领锁、Worker 沙箱生成与清理、MCP 角色配置隔离断言（含 Researcher Profile 禁止访问 PII）、引用校验器对虚构 PMID 的拦截 |
| 专病 RAG & Agent Eval 评估集 | 黄金病例/问答评测集（含病历加工、常规随访、科研纳排翻译、最新指南对比、红线急救、未覆盖拒答） | 抽取字段准确率、纳排规则翻译准确率、引用真实率（100% 匹配库内真实片段）、红线拦截准确率（100%） |
| 端到端集成测试 | Docker Compose 联调测试脚本 | 模拟 HIS 检验/病历推送 -> Agent 二次加工落库 -> 自动纳管与预警 -> 医生 Copilot 生成草稿并签发 -> 患者端收到；科研项目立项 -> 自然语言纳排 -> CRF 自动对齐填报 -> Table 1/脱敏导出；多源指南/PubMed 采集 -> Curation Agent 归纳冲突检测 -> 审核入库 |

---

## 9. 分阶段交付里程碑（Milestone 1–5）

1. **M1 — 基础设施、数据接入管道与临床核心底座（`infra` + `core-service`）**
   - Docker Compose（PG 16 + pgvector、Redis、Nginx）与 `infra/seed` 仿真患者数据生成器；
   - `clinical` Schema 迁移（含 `raw_clinical_event`、`metric_code_mapping`、`enrichment_review_queue`、`disease_feature_snapshot`、科研基础表及 `T2DM`/`HTN` 种子模板）；
   - 接入 Webhook/文件导入 API、幂等落库与同步预警引擎、待纳管筛查与干预草稿审核流、内部鉴权 `/internal/v1/*`。
2. **M2 — 多源知识管线与 Curation Agent（`ai-service/knowledge` & `curation`）**
   - `knowledge` Schema 迁移与混合检索（pgvector + tsvector RRF + `authority_tier` 加权）；
   - 多源连接器（PubMed/PMC 全文、国际指南官网/RSS 监测器、ChiCTR/ClinicalTrials/药监监测、本地批量上传/监听目录/URL/模板导入）；
   - Knowledge Curation Agent（初筛、PICO 归纳、Tier 权威分级冲突检测）。
3. **M3 — Multica-style Claude Code Runtime、落库加工/科研引擎与专病 Skills（`ai-service/runtime` + `enrichment` + `research` + `skills/`）**
   - `agent` Schema、分级队列与 Worker 沙箱执行器（驱动 Claude Code `stream-json`）；
   - 落库前 Clinical Data Enrichment Agent（连接 `raw_clinical_event` -> 置信度门禁 -> 正式表/复核池）；
   - 专病科研引擎（科研纳排规则翻译、CRF 访视窗自动对齐抽取、`research-mcp` 与统计脚本执行、不可逆脱敏导出）；
   - `clinical-mcp`、`knowledge-mcp`、`research-mcp` 角色隔离注入、模型网关适配器、医疗安全红线与引用校验器；
   - 首期 Skill：`data-enricher`、`disease-t2dm`、`disease-htn`、`knowledge-curator`、`clinical-researcher`、`patient-companion`。
4. **M4 — 医患协同 Web 前端（`web-app`）**
   - 医生工作台（队列与待纳管筛查、AI 加工复核池、360 视图与特征快照、Copilot 流式抽屉、草稿审核、多源知识与审核中心、**专病科研工作台**、专病配置与编码映射）；
   - 患者随访端（首页任务、自然语言确认打卡、安全科普对话与急救警示）。
5. **M5 — 全链路验证与多专病扩展验收**
   - 覆盖“临床接入加工 -> 专病管理”、“专病科研队列 -> CRF -> 统计脱敏导出”和“多源知识 -> Curation -> 检索溯源”的 E2E 验证；
   - Eval 评测集调优、私有化模拟网关切换验证；
   - 以“新增第 3 个专病模板（如 `CKD` 慢性肾病）+ 对应 `SKILL.md`”验证零代码扩展能力。
