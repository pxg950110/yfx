# Milestone 6: Medical AI Data Center & Full-Domain Clinical Governance Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Medical AI Data Center across `core-service`, `ai-service`, and `web-app`: full-domain clinical tables (`V5`: encounters, ICD-10 diagnoses, medications, lab/exam reports, clinical documents, data source connectors, ingestion batches), scheduled clinical DB/API incremental extraction (`HIS_DB_VIEW` / `LIS_API` / `FHIR_R4`), multimodal batch ingestion (`CSV`/`JSON`/`PDF`/`TXT`), comprehensive AI entity extraction with drug/ICD-10 normalization and `>= 0.85` confidence gate, 0–100 patient data quality scoring, full-domain synthetic patient factory, background `RuntimeWorker` loop with local demo fallback, and upgraded Doctor Data Center + Patient 360 multi-metric UI.

**Architecture:** `core-service` owns all new `clinical` schema tables via Flyway `V5`, scheduled pull connectors, quality score computation, full-domain dossier read APIs, and atomic bundle commit under `/internal/v1/datacenter/commit-bundle`. `ai-service` performs multimodal parsing, comprehensive entity extraction (`Anthropic` SDK + deterministic Chinese clinical rule fallback), and runs a `lifespan`-managed background `RuntimeWorker`. `web-app` adds `/doctor/data-center` (Element Plus 4-tab console) and upgrades `Patient360View.vue` + `MetricTrendChart.vue`.

**Tech Stack:** Java 17 / Spring Boot 3 / Flyway / H2 & PostgreSQL 16, Python 3.11 / FastAPI / PyMuPDF / Anthropic SDK / `uv`, Vue 3 / TypeScript / Element Plus / Vitest.

## Global Constraints

- **Alibaba Java Coding Guidelines & Global MVC (`core-service`)**: All new Java code MUST strictly follow Global MVC layering (`entity/`, `repository/`, `dto/`, `service/`, `service/impl/`, `controller/`), Chinese Javadoc on all public classes/interfaces/records/methods, braces `{}` on all control flow, `UPPER_SNAKE_CASE` constants, no swallowed exceptions, explicit imports, and Response DTOs (never raw JPA entities) returned by controllers.
- **SQL Portability & Read-Only Safety**: `V5__add_clinical_data_center.sql` must run identically on PostgreSQL 16 and H2 `MODE=PostgreSQL`. `HIS_DB_VIEW` connector SQL validation MUST enforce read-only `SELECT` statements only (reject `INSERT`/`UPDATE`/`DELETE`/`DROP`/`ALTER`/`TRUNCATE`).
- **Privacy & Role Isolation**: `/internal/v1/patients/{pseudoId}/summary` and `/internal/v1/datacenter/commit-bundle` must enforce `X-Internal-Service-Token`, `X-Actor-Role`, strip patient PII (`name`, `patientNo`, `phoneMasked`, `birthDate`), and forbid `RESEARCHER`/`PATIENT` cross-access.
- **UI Component Library (`web-app`)**: Use Element Plus (`ElCard`, `ElTable`, `ElTag`, `ElTabs`, `ElProgress`, `ElForm`, `ElInput`, `ElSelect`, `ElSwitch`, `ElUpload`, `ElButton`, `ElAlert`, `ElMessage`) consistently and maintain clean `data-testid` attributes.
- **Spec Reference**: `docs/superpowers/specs/2026-11-29-medical-ai-data-center-design.md`

---

### Task 1: `core-service` Full-Domain Clinical Schema (`V5`), Quality Scoring, Dossier & Internal Bundle APIs

**Files:**
- Create: `core-service/src/main/resources/db/migration/V5__add_clinical_data_center.sql`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/ClinicalEncounter.java`, `PatientDiagnosis.java`, `MedicationOrder.java`, `LabExamReport.java`, `ClinicalDocument.java`, `DataSourceConnector.java`, `DataIngestionBatch.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/ClinicalEncounterRepository.java`, `PatientDiagnosisRepository.java`, `MedicationOrderRepository.java`, `LabExamReportRepository.java`, `ClinicalDocumentRepository.java`, `DataSourceConnectorRepository.java`, `DataIngestionBatchRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/dto/PatientDataQualityResponse.java`, `PatientDossierResponse.java`, `CommitClinicalBundleRequest.java`, `DataCenterOverviewResponse.java` (plus domain response DTOs `ClinicalEncounterResponse`, `PatientDiagnosisResponse`, `MedicationOrderResponse`, `LabExamReportResponse`, `ClinicalDocumentResponse`, `DataSourceConnectorResponse`, `DataIngestionBatchResponse`)
- Create: `core-service/src/main/java/com/yfx/clinical/service/DataCenterService.java`, `core-service/src/main/java/com/yfx/clinical/service/impl/DataCenterServiceImpl.java`
- Create: `core-service/src/main/java/com/yfx/clinical/controller/DataCenterController.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/dto/DeidentifiedPatientSummaryResponse.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/service/InternalClinicalService.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/service/impl/InternalClinicalServiceImpl.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/controller/InternalClinicalController.java`
- Test: `core-service/src/test/java/com/yfx/clinical/service/DataCenterServiceTest.java`, `core-service/src/test/java/com/yfx/clinical/controller/DataCenterControllerTest.java`

**Interfaces:**
- Produces:
  - `GET /api/clinical/v1/datacenter/overview` -> `DataCenterOverviewResponse`
  - `GET /api/clinical/v1/datacenter/quality` -> `List<PatientDataQualityResponse>`
  - `GET /api/clinical/v1/patients/{patientId}/dossier` -> `PatientDossierResponse`
  - `POST /internal/v1/datacenter/commit-bundle` -> `Map<String, Object>` (atomic bundle commit + ICD-10 auto-screening + metric alerting)
  - Enhanced `GET /internal/v1/patients/{pseudoId}/summary` including de-identified `encounters`, `diagnoses`, `medications`, `recentReports`, `clinicalNoteSummaries`, `dataQualityScore`.

- [ ] **Step 1: Write failing `DataCenterServiceTest.java` & `DataCenterControllerTest.java`**

Test cases must verify:
1. V5 migration creates all 7 new tables cleanly under `clinical` schema.
2. `commitBundle` atomically persists encounter, diagnoses (triggering `CANDIDATE` enrollment via ICD-10 `E11.2`/`N18.3`), medications, lab report, clinical document, and metrics (triggering `AlertEvent` when critical).
3. `computePatientQuality(patientId)` calculates exact weights (15+15+20+20+15+15 = 100) and lists `missingDomains` accurately when domains are absent.
4. `GET /api/clinical/v1/patients/{id}/dossier` returns full patient dossier; `GET /internal/v1/patients/{pseudoId}/summary` exposes de-identified full-domain context without PII and still blocks `PATIENT` cross-access and `RESEARCHER`.

- [ ] **Step 2: Run tests to verify RED failure**

Run: `mvn -f core-service/pom.xml test -Dtest=DataCenterServiceTest,DataCenterControllerTest`
Expected: FAIL.

- [ ] **Step 3: Implement `V5__add_clinical_data_center.sql`, entities, repositories, DTOs, `DataCenterServiceImpl`, `DataCenterController`, and internal bundle/summary extensions**

Key SQL tables in `V5__add_clinical_data_center.sql`:
```sql
CREATE TABLE clinical.clinical_encounter (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    encounter_no VARCHAR(64) NOT NULL,
    encounter_type VARCHAR(32) NOT NULL,
    department VARCHAR(64) NOT NULL,
    attending_doctor VARCHAR(64),
    visit_at TIMESTAMP NOT NULL,
    discharge_at TIMESTAMP,
    chief_complaint VARCHAR(512),
    raw_event_id BIGINT REFERENCES clinical.raw_clinical_event(id),
    UNIQUE (patient_id, encounter_no)
);

CREATE TABLE clinical.patient_diagnosis (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    encounter_id BIGINT REFERENCES clinical.clinical_encounter(id),
    icd10_code VARCHAR(32) NOT NULL,
    disease_name VARCHAR(128) NOT NULL,
    diagnosis_type VARCHAR(32) NOT NULL DEFAULT 'PRIMARY',
    diagnosed_at TIMESTAMP NOT NULL,
    source_status VARCHAR(32) NOT NULL DEFAULT 'CONFIRMED',
    raw_event_id BIGINT REFERENCES clinical.raw_clinical_event(id)
);

CREATE TABLE clinical.medication_order (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    encounter_id BIGINT REFERENCES clinical.clinical_encounter(id),
    drug_name VARCHAR(128) NOT NULL,
    generic_name VARCHAR(128) NOT NULL,
    dosage VARCHAR(64) NOT NULL,
    frequency VARCHAR(64) NOT NULL,
    route VARCHAR(32) NOT NULL DEFAULT '口服',
    start_date DATE NOT NULL,
    end_date DATE,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    raw_event_id BIGINT REFERENCES clinical.raw_clinical_event(id)
);

CREATE TABLE clinical.lab_exam_report (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    encounter_id BIGINT REFERENCES clinical.clinical_encounter(id),
    report_type VARCHAR(32) NOT NULL,
    report_name VARCHAR(128) NOT NULL,
    summary_text TEXT,
    items_json TEXT NOT NULL DEFAULT '[]',
    reported_at TIMESTAMP NOT NULL,
    abnormal_flag VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
    raw_event_id BIGINT REFERENCES clinical.raw_clinical_event(id)
);

CREATE TABLE clinical.clinical_document (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    encounter_id BIGINT REFERENCES clinical.clinical_encounter(id),
    doc_type VARCHAR(32) NOT NULL,
    title VARCHAR(256) NOT NULL,
    content_text TEXT NOT NULL,
    structured_json TEXT NOT NULL DEFAULT '{}',
    authored_at TIMESTAMP NOT NULL,
    raw_event_id BIGINT REFERENCES clinical.raw_clinical_event(id)
);

CREATE TABLE clinical.data_source_connector (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(128) NOT NULL UNIQUE,
    source_type VARCHAR(32) NOT NULL,
    endpoint_or_path VARCHAR(512) NOT NULL,
    config_json TEXT NOT NULL DEFAULT '{}',
    cron_expr VARCHAR(64) NOT NULL DEFAULT '0 */30 * * * *',
    watermark_column VARCHAR(64) NOT NULL DEFAULT 'updated_at',
    watermark_value VARCHAR(64),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(32) NOT NULL DEFAULT 'IDLE',
    last_sync_at TIMESTAMP,
    total_ingested BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.data_ingestion_batch (
    id BIGSERIAL PRIMARY KEY,
    connector_id BIGINT REFERENCES clinical.data_source_connector(id),
    batch_no VARCHAR(64) NOT NULL UNIQUE,
    source_format VARCHAR(32) NOT NULL,
    total_records INTEGER NOT NULL DEFAULT 0,
    auto_committed INTEGER NOT NULL DEFAULT 0,
    flagged_review INTEGER NOT NULL DEFAULT 0,
    failed_records INTEGER NOT NULL DEFAULT 0,
    quality_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED',
    error_message TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMP
);

CREATE INDEX idx_encounter_patient_visit ON clinical.clinical_encounter (patient_id, visit_at);
CREATE INDEX idx_diagnosis_patient_icd ON clinical.patient_diagnosis (patient_id, icd10_code);
CREATE INDEX idx_medication_patient_status ON clinical.medication_order (patient_id, status);
CREATE INDEX idx_report_patient_time ON clinical.lab_exam_report (patient_id, reported_at);
CREATE INDEX idx_document_patient_time ON clinical.clinical_document (patient_id, authored_at);
```

- [ ] **Step 4: Run full Java test suite and commit**

Run: `mvn -f core-service/pom.xml test`
Expected: PASS.

```bash
git add core-service/
git commit -m "feat(datacenter): add V5 full-domain clinical schema, quality scoring, dossier, and internal bundle APIs"
```

---

### Task 2: `core-service` Scheduled Clinical Extraction (`HIS_DB_VIEW` / `LIS_API` / `FHIR_R4`) & Full Synthetic Data Factory

**Files:**
- Modify: `core-service/src/main/java/com/yfx/clinical/ClinicalApplication.java` (enable `@EnableScheduling`)
- Create: `core-service/src/main/java/com/yfx/clinical/service/ClinicalSourceExtractor.java`
- Create: `core-service/src/main/java/com/yfx/clinical/service/impl/ClinicalConnectorSyncServiceImpl.java`, `FullClinicalDataFactoryServiceImpl.java`
- Create: `core-service/src/main/java/com/yfx/clinical/service/ClinicalConnectorSyncService.java`, `FullClinicalDataFactoryService.java`
- Create: `core-service/src/main/java/com/yfx/clinical/dto/CreateConnectorRequest.java`, `SyntheticFactoryRequest.java`, `SyntheticFactoryResponse.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/controller/DataCenterController.java`
- Modify: `infra/seed/generate_seed.py`, `infra/seed/test_generate_seed.py` (add `--mode full` full-domain seeding)
- Test: `core-service/src/test/java/com/yfx/clinical/service/ClinicalConnectorSyncServiceTest.java`, `core-service/src/test/java/com/yfx/clinical/service/FullClinicalDataFactoryTest.java`

**Interfaces:**
- Produces:
  - `GET /api/clinical/v1/datacenter/connectors`, `POST /api/clinical/v1/datacenter/connectors`, `POST /api/clinical/v1/datacenter/connectors/{id}/test`, `POST /api/clinical/v1/datacenter/connectors/{id}/sync`, `PATCH /api/clinical/v1/datacenter/connectors/{id}/toggle`
  - `GET /api/clinical/v1/datacenter/batches`
  - `POST /api/clinical/v1/datacenter/synthetic-factory` -> `SyntheticFactoryResponse` (`patientsCreated`, `encountersCreated`, `diagnosesCreated`, `medicationsCreated`, `reportsCreated`, `documentsCreated`, `metricsCreated`, `batchNo`, `averageQualityScore`).

- [ ] **Step 1: Write failing tests for connector SQL read-only guard, watermark incremental sync, and synthetic data factory**

Test cases:
1. `HIS_DB_VIEW` connector rejects non-SELECT SQL (`DELETE FROM ...`, `DROP TABLE ...`) with `IllegalArgumentException`.
2. `syncConnector(id)` pulls incremental records from mock/simulated `HIS_DB_VIEW` / `LIS_API` / `FHIR_R4`, persists `raw_clinical_event` idempotently, commits full-domain bundles, advances `watermarkValue`, and logs a `data_ingestion_batch`.
3. `generateFullCohort(request)` generates requested patients across `T2DM`, `HTN`, `CKD`, `COMORBID` with complete encounters, ICD-10 diagnoses, medications, lab/exam reports, Chinese clinical documents, 90-day multi-metric trends, and achieves average patient data quality score `>= 95.0`.

- [ ] **Step 2: Run tests to verify RED failure**

Run: `mvn -f core-service/pom.xml test -Dtest=ClinicalConnectorSyncServiceTest,FullClinicalDataFactoryTest`
Expected: FAIL.

- [ ] **Step 3: Implement `ClinicalConnectorSyncServiceImpl`, `FullClinicalDataFactoryServiceImpl`, controller endpoints, and `infra/seed/generate_seed.py` full mode**

- Ensure `JdbcViewClinicalExtractor` checks normalized SQL (`SELECT ...` only, rejects DML/DDL keywords) and uses `NamedParameterJdbcTemplate` / `DriverManagerDataSource` when external JDBC URL is provided, while supporting `mock://his-view` / `mock://lis-api` / `mock://fhir-r4` deterministic clinical extraction streams for offline tests and local demo.
- Register `@Scheduled(fixedDelayString = "${yfx.datacenter.poll-interval-ms:1800000}")` in `ClinicalConnectorSyncServiceImpl` (with `@ConditionalOnProperty(name = "yfx.datacenter.scheduling-enabled", havingValue = "true", matchIfMissing = false)` disabled in unit tests unless explicitly tested, and enabled in `application-local.yml`!).

- [ ] **Step 4: Run Java & Seed pytest suites to verify GREEN and commit**

Run:
```bash
mvn -f core-service/pom.xml test
uv run --with pytest pytest infra/seed/test_generate_seed.py -v
```
Expected: All PASS.

```bash
git add core-service/ infra/seed/
git commit -m "feat(datacenter): add scheduled clinical DB/API extraction and full synthetic data factory"
```

---

### Task 3: `ai-service` Comprehensive Entity Extractor, Multimodal Batch Importer, Background Worker Loop & Local Demo Executor

**Files:**
- Create: `ai-service/app/enrichment/comprehensive.py`
- Create: `ai-service/app/enrichment/batch_importer.py`
- Modify: `ai-service/app/enrichment/service.py` (add `commit_clinical_bundle` on `CoreServiceBridge`)
- Modify: `ai-service/app/runtime/worker.py` (add `LocalClinicalDemoExecutor` fallback when `ANTHROPIC_API_KEY` is unset and `claude` CLI is absent/offline)
- Modify: `ai-service/app/runtime/router.py` (add `/datacenter/extract-preview`, `/datacenter/commit-extracted`, `/datacenter/import-batch`)
- Modify: `ai-service/app/config.py`, `ai-service/app/main.py` (background `RuntimeWorker` polling task in `lifespan`, controlled by `settings.enable_background_worker`)
- Test: `ai-service/tests/test_datacenter_ai.py`

**Interfaces:**
- Produces:
  - `ComprehensiveClinicalBundle`, `RuleBasedClinicalExtractor`, `AnthropicComprehensiveExtractor`, `ComprehensiveEnrichmentService`
  - `MultimodalBatchImporter.parse_and_ingest(filename, data, disease_code)` (`CSV`, `JSON`, `PDF`, `TXT`)
  - `LocalClinicalDemoExecutor` (queries `CoreServiceBridge` / `HybridRetriever` to generate grounded `[chunk:<id>]` demo responses when offline)
  - `POST /api/ai/v1/datacenter/extract-preview`, `POST /api/ai/v1/datacenter/commit-extracted`, `POST /api/ai/v1/datacenter/import-batch`.

- [ ] **Step 1: Write failing `ai-service/tests/test_datacenter_ai.py`**

Test cases:
1. `RuleBasedClinicalExtractor` extracts encounter, ICD-10 diagnosis (`E11.2`, `I10`), brand->generic medication normalization (`拜唐苹` -> `阿卡波糖`, `络活喜` -> `氨氯地平`), lab metrics (`HbA1c`, `FBG`, `eGFR`, `sbp/dbp`), and confidence score from Chinese discharge summary text.
2. `ComprehensiveEnrichmentService` routes `confidence >= 0.85` to `/internal/v1/datacenter/commit-bundle` and `< 0.85` to `/internal/v1/enrichment/flag`.
3. `MultimodalBatchImporter` parses `CSV`, `JSON`, `PDF` (generated via PyMuPDF), and `TXT` batches and returns batch stats (`total_records`, `auto_committed`, `flagged_review`).
4. `LocalClinicalDemoExecutor` produces `stream-json` lines with `thinking`, `tool_use`, `text` (citing `[chunk:<id>]` from `HybridRetriever` if present), and `result` so `RuntimeWorker` completes runs cleanly offline.

- [ ] **Step 2: Run test to verify RED failure**

Run: `uv run --directory ai-service pytest tests/test_datacenter_ai.py -v`
Expected: FAIL.

- [ ] **Step 3: Implement `comprehensive.py`, `batch_importer.py`, `LocalClinicalDemoExecutor`, `lifespan` worker loop, and endpoints**

- `settings.enable_background_worker: bool = True` (disabled inside `TestClient` tests if desired or safely handles SQLite/DB errors with short sleep `0.5s` and clean shutdown via `asyncio.Task.cancel()`).
- In `RuntimeWorker.__init__`: if `executor` is `None`, check `shutil.which("claude")` and `os.environ.get("ANTHROPIC_API_KEY")` — if live Claude CLI + API key are available use `SubprocessClaudeExecutor`, otherwise fall back cleanly to `LocalClinicalDemoExecutor` (fetching de-identified patient summary if `patientPseudoId` is in `context` + running `HybridRetriever` to produce `[chunk:<id>]` citations!).

- [ ] **Step 4: Run full Python & Eval test suites to verify GREEN and commit**

Run:
```bash
uv run --directory ai-service pytest -v
uv run --directory ai-service python -m evals.run_eval
```
Expected: All PASS.

```bash
git add ai-service/
git commit -m "feat(ai): add comprehensive clinical entity extractor, multimodal batch importer, and background worker loop"
```

---

### Task 4: `web-app`「医疗 AI 数据中心」Console, Upgraded Patient 360 & Local Full-Stack Verification

**Files:**
- Modify: `web-app/src/api/clinical.ts`, `web-app/src/api/ai.ts`
- Modify: `web-app/src/router/index.ts`, `web-app/src/layouts/DoctorLayout.vue` (add `/doctor/data-center` route & nav link `"AI 数据中心"`)
- Create: `web-app/src/views/doctor/DataCenterView.vue` (4 Element Plus tabs: Overview & Quality, Connectors & Batch Import, AI Extraction & Governance Workbench, Synthetic Data Factory)
- Modify: `web-app/src/components/MetricTrendChart.vue` (dynamic title/unit/target bounds + X-axis label thinning max ~8 ticks so labels never overlap)
- Modify: `web-app/src/views/doctor/Patient360View.vue` (metric selector tabs switching `MetricTrendChart` series/bounds + full-domain clinical dossier Tabs: Quality Score, Encounters, ICD-10 Diagnoses, Medications, Lab/Exam Reports, Clinical Documents)
- Create: `web-app/tests/data-center.spec.ts`
- Modify: `web-app/tests/doctor-workbench.spec.ts`

**Interfaces:**
- Produces:
  - `/doctor/data-center` (`DataCenterView.vue`)
  - Multi-metric tab switcher & X-axis thinned `MetricTrendChart.vue`
  - Full-domain `Patient360View.vue` reading `clinicalApi.getPatientDossier(patientId)`.

- [ ] **Step 1: Write failing `web-app/tests/data-center.spec.ts` & extend `doctor-workbench.spec.ts`**

Test cases:
1. `DataCenterView.vue` renders overview metrics, patient quality table (`ElTable`), connectors with test/sync triggers, multimodal upload, AI extract-preview split view, and synthetic data factory trigger.
2. `MetricTrendChart.vue` renders dynamic metric title/unit/target band and thins X-axis labels (`<= 10` visible ticks even with 30+ data points).
3. `Patient360View.vue` loads `getPatientDossier`, switches metric chart tabs cleanly (`fasting_glucose` vs `sbp` vs `egfr`), and renders Encounters, Diagnoses, Medications, Lab Reports, and Clinical Documents tabs.

- [ ] **Step 2: Run tests to verify RED failure**

Run: `npm --prefix web-app test`
Expected: FAIL.

- [ ] **Step 3: Implement API client extensions, `DataCenterView.vue`, `MetricTrendChart.vue` & `Patient360View.vue` upgrades, and router/nav wiring**

- Ensure zero `window.alert()`, full Element Plus (`ElTabs`, `ElTable`, `ElCard`, `ElProgress`, `ElTag`, `ElForm`, `ElInput`, `ElSelect`, `ElSwitch`, `ElUpload`, `ElButton`, `ElAlert`, `ElMessage`), and clean responsive styles.

- [ ] **Step 4: Run ALL monorepo tests/builds & live Chrome DevTools verification on restarted local servers, then commit**

Run:
```bash
npm --prefix web-app test
npm --prefix web-app run build
mvn -f core-service/pom.xml test
uv run --directory ai-service pytest -v
```
Expected: All PASS cleanly.

```bash
git add web-app/
git commit -m "feat(web): add Medical AI Data Center view and upgrade Patient 360 multi-metric dossier"
```

