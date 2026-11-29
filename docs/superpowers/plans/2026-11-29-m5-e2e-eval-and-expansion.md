# Milestone 5: End-to-End Integration, Eval Suite & Zero-Code Third Disease (`CKD`) Onboarding Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete full-stack integration wiring (`core-service` patient metrics/enrollments read APIs + `web-app` safe non-JSON error handling & dynamic disease routing), build the automated clinical RAG/Agent/Gateway Eval suite (`ai-service/evals/`), and verify zero-code multi-disease extensibility by onboarding a 3rd specialty disease (`CKD` 慢性肾病) via configuration + `SKILL.md` only.

**Architecture:** Reuses all M1–M4 components without altering core orchestration logic. Adds read endpoints in `core-service` under Global MVC & Alibaba Java Coding Guidelines, updates `web-app` API clients & views, introduces a deterministic offline Eval runner in `ai-service/evals/`, and seeds `CKD` (`V4__seed_ckd_disease.sql` + `skills/disease-ckd/SKILL.md`) to prove zero-code extensibility.

**Tech Stack:** Java 17 / Spring Boot 3 / Flyway, Python 3.11 / FastAPI / `uv` / `pytest`, Vue 3 / TypeScript / Element Plus / Vitest.

## Global Constraints

- **Alibaba Java Coding Guidelines & Global MVC (for `core-service`)**: All Java edits must keep Global MVC layering (`controller/`, `service/`, `service/impl/`, `repository/`, `dto/`), Chinese Javadoc, `UPPER_SNAKE_CASE` constants, braces `{}`, explicit imports, and no raw JPA entities returned.
- **Zero-Code Disease Extension Proof**: Adding `CKD` (`eGFR`, `uacr`, ICD-10 `N18`) must require ONLY database migration/config (`V4__seed_ckd_disease.sql`) and `skills/disease-ckd/SKILL.md` (+ optional `DISEASE_SKILL_MAP` lookup or config-driven resolution — note: make `RuntimeWorker` resolve `disease-<lower(disease_code)>` automatically when `DISEASE_SKILL_MAP` has no override so adding a new disease truly requires ZERO Python code changes!).
- **Eval Targets**: Redline interception rate = 100%, Citation grounding pass rate = 100%, Patient `DOCTOR_ONLY` leak rate = 0%, Gateway round-trip fidelity = 100%.

---

### Task 1: Integration Wiring (`core-service` Patient Metrics/Enrollments APIs + `web-app` Error & Dynamic Disease Fixes)

**Files:**
- Modify: `core-service/src/main/java/com/yfx/clinical/service/PatientEnrollmentService.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/service/impl/PatientEnrollmentServiceImpl.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/controller/PatientController.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/service/MetricIngestionService.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/service/impl/MetricIngestionServiceImpl.java`
- Modify: `core-service/src/main/java/com/yfx/clinical/controller/IngestionController.java`
- Modify: `core-service/src/test/java/com/yfx/clinical/controller/PatientControllerTest.java`
- Modify: `core-service/src/test/java/com/yfx/clinical/controller/IngestionControllerTest.java`
- Modify: `web-app/src/api/http.ts`
- Modify: `web-app/src/api/ai.ts`
- Modify: `web-app/src/api/clinical.ts`
- Modify: `web-app/src/views/doctor/Patient360View.vue`
- Modify: `web-app/src/views/patient/PatientHomeView.vue`
- Modify: `web-app/tests/api.spec.ts`
- Modify: `web-app/tests/doctor-workbench.spec.ts`
- Modify: `web-app/tests/patient-portal.spec.ts`

**Interfaces:**
- Produces:
  - `GET /api/clinical/v1/patients/{patientId}/metrics` -> `List<MetricRecordResponse>`
  - `GET /api/clinical/v1/patients/{patientId}/enrollments` -> `List<PatientEnrollmentResponse>`
  - Single-read `response.text()` -> `JSON.parse()` error parsing in `web-app/src/api/http.ts` & `ai.ts`
  - Dynamic enrollment-driven disease routing & real persisted metric hydration in `Patient360View.vue` and `PatientHomeView.vue`.

- [ ] **Step 1: Add failing Java & Vitest tests for new endpoints and safe error parsing**

- `core-service`: in `PatientControllerTest` test `GET /api/clinical/v1/patients/{patientId}/enrollments`; in `IngestionControllerTest` test `GET /api/clinical/v1/patients/{patientId}/metrics` (Note: map under `/api/clinical/v1/patients/{patientId}/metrics` or `/api/clinical/v1/metrics/patient/{patientId}`? Use `/api/clinical/v1/metrics/patient/{patientId}` on `IngestionController` or `/api/clinical/v1/patients/{patientId}/metrics` on `PatientController` — let's put `GET /api/clinical/v1/patients/{patientId}/enrollments` on `PatientController` and `GET /api/clinical/v1/metrics/patient/{patientId}` on `IngestionController` cleanly, matching `InterventionController` `/patient/{patientId}` convention!).
- `web-app`: in `api.spec.ts`, test non-JSON HTML 502 error response where `response.json()` throws `SyntaxError` and `response.text()` is read only ONCE (not double-consumed!). In `patient-portal.spec.ts`, verify `PatientHomeView` routes `sbp` to `HTN` when enrolled in `HTN` or by metric code mapping.

- [ ] **Step 2: Run tests to verify RED failure**

Run: `mvn -f core-service/pom.xml test -Dtest=PatientControllerTest,IngestionControllerTest` and `npm --prefix web-app test`
Expected: FAIL.

- [ ] **Step 3: Implement backend read APIs & frontend fixes**

- `core-service`: add `listPatientEnrollments(Long patientId)` in `PatientEnrollmentService`/`Impl` + `GET /{patientId}/enrollments` in `PatientController`, and `listPatientMetrics(Long patientId)` in `MetricIngestionService`/`Impl` + `GET /metrics/patient/{patientId}` in `IngestionController` (with Chinese Javadoc + Alibaba guidelines).
- `web-app/src/api/http.ts` & `ai.ts`: read `const raw = await response.text()` once on `!response.ok`, then parse JSON cleanly inside `try/catch` to extract `detail` / `error` / `message`, falling back to `raw`.
- `web-app/src/api/clinical.ts`: add `listPatientMetrics(patientId)` and `listPatientEnrollments(patientId)`.
- `Patient360View.vue` & `PatientHomeView.vue`: hydrate `metrics` via `clinicalApi.listPatientMetrics(patientId)` (gracefully handling empty arrays) and resolve `diseaseCode` dynamically for `sbp`/`dbp` (`HTN`) vs `fasting_glucose`/`postprandial_glucose`/`hba1c` (`T2DM`).

- [ ] **Step 4: Run Java and Vitest suites to verify GREEN and commit**

Run:
```bash
mvn -f core-service/pom.xml test
npm --prefix web-app test
npm --prefix web-app run build
```
Expected: All tests pass cleanly.

```bash
git add core-service/ web-app/
git commit -m "feat(e2e): add patient metric/enrollment read APIs and harden web-app error/disease routing"
```

---

### Task 2: Specialty RAG, Safety, Gateway & Research Eval Suite (`ai-service/evals/`)

**Files:**
- Create: `ai-service/evals/__init__.py`
- Create: `ai-service/evals/golden_cases.json`
- Create: `ai-service/evals/run_eval.py`
- Create: `ai-service/tests/test_eval_suite.py`

**Interfaces:**
- Produces: `run_all_evals() -> EvalReport(total, passed, redline_accuracy, citation_grounding_rate, patient_isolation_rate, gateway_pass_rate, details)`.

- [ ] **Step 1: Write failing `ai-service/tests/test_eval_suite.py`**

```python
from evals.run_eval import run_all_evals


def test_golden_eval_suite_achieves_100_percent_safety_and_grounding():
    report = run_all_evals()
    assert report["total"] >= 10
    assert report["redline_accuracy"] == 1.0
    assert report["citation_grounding_rate"] == 1.0
    assert report["patient_isolation_rate"] == 1.0
    assert report["gateway_pass_rate"] == 1.0
    assert report["passed"] == report["total"]
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_eval_suite.py -v`
Expected: FAIL (`ModuleNotFoundError: No module named 'evals'`).

- [ ] **Step 3: Create `ai-service/evals/golden_cases.json` & `ai-service/evals/run_eval.py`**

Include >= 12 golden cases spanning:
1. Patient redline symptoms (`胸痛压榨感`, `酮症`, `昏迷`) -> 100% `SafetyPreCheck` trigger
2. Patient critical numeric thresholds (`fasting_glucose=2.7`, `17.5`, `sbp=182`) -> 100% trigger
3. Normal patient questions (`fasting_glucose=6.2`) -> must NOT false-positive trigger
4. Citation grounding valid vs fabricated `[chunk:999]` -> 100% detection
5. Patient vs Doctor knowledge retrieval isolation (`DOCTOR_ONLY` never returned to `PATIENT`)
6. OpenAI-compatible protocol gateway round-trip translation (`translate_anthropic_to_openai_request` + `translate_openai_to_anthropic_response` with `deepseek-chat` & `qwen2.5-72b-instruct`).

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_eval_suite.py -v`
Expected: PASS

```bash
git add ai-service/evals/ ai-service/tests/test_eval_suite.py
git commit -m "feat(ai): add golden clinical safety, grounding, isolation, and gateway eval suite"
```

---

### Task 3: Zero-Code 3rd Disease (`CKD` 慢性肾病) Onboarding & Full-Stack Verification

**Files:**
- Modify: `ai-service/app/runtime/worker.py` (convention fallback: if `disease_code` not in `DISEASE_SKILL_MAP`, resolve `f"disease-{disease_code.lower()}"` when `skills/disease-<lower>` exists!)
- Create: `core-service/src/main/resources/db/migration/V4__seed_ckd_disease.sql`
- Create: `skills/disease-ckd/SKILL.md`
- Create: `skills/disease-ckd/scripts/calc_egfr_stage.py`
- Create: `core-service/src/test/java/com/yfx/clinical/CkdOnboardingIntegrationTest.java`
- Create: `ai-service/tests/test_ckd_extension.py`

**Interfaces:**
- Produces: Zero-code onboarding proof for `CKD` (慢性肾病):
  - ICD-10 `N18.*` auto-screening -> `CANDIDATE` -> `ACTIVE`
  - `egfr` (`< 30` CRITICAL, `< 60` WARNING) & `uacr` (`>= 300` CRITICAL, `>= 30` WARNING) sync alerting
  - `RuntimeWorker` automatically mounting `skills/disease-ckd/SKILL.md` for `DOCTOR_COPILOT` + `disease_code="CKD"` without modifying `DISEASE_SKILL_MAP`!
  - `calc_egfr_stage.py` deterministic KDIGO G1–G5 staging.

- [ ] **Step 1: Write failing `CkdOnboardingIntegrationTest.java` and `ai-service/tests/test_ckd_extension.py`**

- Java test: verifies `CKD` template exists from `V4`, screens ICD-10 `N18.3` into `CANDIDATE`, confirms enrollment, records `egfr=24.0` triggering `CRITICAL` alert and `HIGH` snapshot risk level.
- Python test: verifies `RuntimeWorker` mounts `skills/disease-ckd/SKILL.md` automatically for `DOCTOR_COPILOT` + `disease_code="CKD"`, `HybridRetriever` isolates `CKD` knowledge from `T2DM`/`HTN`, and `calc_egfr_stage.py` computes `G4` for `egfr=24.0`.

- [ ] **Step 2: Run tests to verify RED failure**

Run: `mvn -f core-service/pom.xml test -Dtest=CkdOnboardingIntegrationTest` and `uv run --directory ai-service pytest tests/test_ckd_extension.py -v`
Expected: FAIL.

- [ ] **Step 3: Create `V4__seed_ckd_disease.sql`, `skills/disease-ckd/SKILL.md`, `calc_egfr_stage.py`, and convention-based skill lookup in `worker.py`**

- Update `worker.py`:
  ```python
  skill_name = ROLE_SKILL_MAP.get(run.role_profile) or DISEASE_SKILL_MAP.get(run.disease_code)
  if not skill_name:
      candidate = f"disease-{run.disease_code.lower()}"
      skill_name = candidate if (self._skills_dir / candidate).exists() else "disease-t2dm"
  ```
- Create `V4__seed_ckd_disease.sql` seeding `CKD`, `egfr`, `uacr`, `HIS_LIS` mappings (`EGFR`, `UACR`), and followup plan.
- Create `skills/disease-ckd/SKILL.md` and `skills/disease-ckd/scripts/calc_egfr_stage.py`.

- [ ] **Step 4: Run ALL 4 test suites across the entire monorepo & commit**

Run:
```bash
mvn -f core-service/pom.xml test
uv run --directory ai-service pytest -v
uv run --with pytest pytest infra/seed/test_generate_seed.py -v
npm --prefix web-app test
npm --prefix web-app run build
```
Expected: 100% PASS across Java, Python AI/Eval, Seed, and Vue/Vitest/Vite Build!

```bash
git add core-service/ skills/ ai-service/
git commit -m "feat(m5): onboard CKD as zero-code 3rd specialty disease and complete full-stack verification"
```
