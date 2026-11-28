# Milestone 1: Infrastructure, Data Ingestion & Clinical/Research Core Service Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the containerized infrastructure baseline (`infra/`), synthetic seed generator (`infra/seed/`), and the Java Spring Boot 3 clinical & research core service (`core-service/`) covering multi-disease templates (`T2DM`, `HTN`), raw event ingestion, enrichment review queue, synchronous threshold alerting, feature snapshots, intervention draft approval, internal de-identified APIs, and research cohort/CRF management.

**Architecture:** `core-service` owns the `clinical` PostgreSQL schema via Flyway and acts as the single source of truth for patient records, disease rules, alerts, and research cohorts. External AI services (`ai-service` in M2/M3) access clinical data strictly through `/internal/v1/*` with role-based de-identification (`patient_pseudo_id` / `subject_code`) and never connect directly to `clinical` tables.

**Tech Stack:** Java 17 (`17.0.12`), Maven (`3.9.9`), Spring Boot `3.3.5`, Spring Data JPA, Flyway, H2 (PostgreSQL compatibility mode for local `mvn test`), PostgreSQL 16 (`pgvector/pgvector:pg16`), Redis 7, Nginx, Python `3.11` (for `infra/seed`).

## Global Constraints

- **Database Schema Isolation**: All clinical, ingestion, and research tables live in schema `clinical`, managed exclusively by `core-service` Flyway migrations (`core-service/src/main/resources/db/migration/`).
- **Internal API De-identification**: `/internal/v1/*` requires `X-Internal-Service-Token`, `X-Actor-Role` (`DOCTOR` | `PATIENT` | `SYSTEM` | `RESEARCHER`), and `X-Actor-Id`. Patient PII (`name`, `phone_masked`, `birth_date`, `patient_no`) must never leave `/internal/v1/*`; expose `patient_pseudo_id` (clinical) or `subject_code` (research) only.
- **Role Isolation**: When `X-Actor-Role = PATIENT`, restrict reads/writes strictly to `patientId == X-Actor-Id` and forbid reading `DRAFT` interventions. When `X-Actor-Role = RESEARCHER`, expose de-identified cohort/CRF records only and forbid reading raw patient PII.
- **Test Execution**: Local environment lacks Docker Desktop (`docker` not installed), so default `mvn test` profile uses H2 `MODE=PostgreSQL` + Flyway; `infra/docker-compose.yml` targets PostgreSQL 16 + pgvector in container environments.
- **Alibaba Java Coding Guidelines (Mandatory)**: All Java code must comply with core Alibaba Java Coding Guidelines: (1) always use braces `{}` on `if`/`else`/`for`/`while`; (2) extract magic strings/numbers into `UPPER_SNAKE_CASE` constants; (3) never swallow exceptions (`catch (Exception ignored) {}` is forbidden — log via SLF4J or rethrow); (4) use `Objects.equals` / constant-first `.equals()`; (5) POJO boolean fields must not start with `is`; (6) add concise Chinese Javadoc (中文 Javadoc) on public classes/services/controllers/repositories; (7) use `BigDecimal` or explicit rounding helpers cleanly and validate inputs explicitly.
- **Global MVC Package Structure (Mandatory)**: Organize Java classes under `com.yfx.clinical` using global MVC layered directories: `controller/`, `service/`, `service/impl/`, `repository/`, `entity/`, `dto/`, and `exception/` (plus matching `src/test/java/com/yfx/clinical/controller/`, `service/`, etc.). Controllers bind validated DTOs (`dto/`) rather than raw JPA entities (`entity/`), and call Service interfaces (`service/`) implemented in `service/impl/`.
- **Spec Reference**: `docs/superpowers/specs/2026-11-28-specialty-disease-agent-design.md`

---

### Task 1: Repository Init, Infra Stack & Spring Boot Skeleton

**Files:**
- Create: `.gitignore`
- Create: `infra/docker-compose.yml`
- Create: `infra/postgres/init.sql`
- Create: `infra/nginx/nginx.conf`
- Create: `core-service/pom.xml`
- Create: `core-service/src/main/java/com/yfx/clinical/ClinicalApplication.java`
- Create: `core-service/src/main/resources/application.yml`
- Create: `core-service/src/test/resources/application-test.yml`
- Test: `core-service/src/test/java/com/yfx/clinical/ClinicalApplicationTests.java`

**Interfaces:**
- Produces: `ClinicalApplication`, Maven project `com.yfx:core-service:0.1.0-SNAPSHOT`, `/actuator/health` & `/api/clinical/v1/health`.

- [ ] **Step 1: Initialize git repo and `.gitignore`**

Run in `D:\pxg\yfx`:
```bash
git init
```

Write `.gitignore`:
```gitignore
target/
.mvn/
*.log
.venv/
__pycache__/
*.pyc
node_modules/
dist/
.env
/tmp/
```

- [ ] **Step 2: Create `infra/docker-compose.yml`, `infra/postgres/init.sql`, and `infra/nginx/nginx.conf`**

`infra/postgres/init.sql`:
```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE SCHEMA IF NOT EXISTS clinical;
CREATE SCHEMA IF NOT EXISTS knowledge;
CREATE SCHEMA IF NOT EXISTS agent;
```

`infra/docker-compose.yml`:
```yaml
services:
  postgres:
    image: pgvector/pgvector:pg16
    environment:
      POSTGRES_DB: yfx_platform
      POSTGRES_USER: yfx
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD:-yfx_dev_pass}
    ports:
      - "5432:5432"
    volumes:
      - pg_data:/var/lib/postgresql/data
      - ./postgres/init.sql:/docker-entrypoint-initdb.d/init.sql:ro
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U yfx -d yfx_platform"]
      interval: 5s
      timeout: 5s
      retries: 10

  redis:
    image: redis:7-alpine
    ports:
      - "6379:6379"
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 10

  nginx:
    image: nginx:1.27-alpine
    ports:
      - "8080:80"
    volumes:
      - ./nginx/nginx.conf:/etc/nginx/conf.d/default.conf:ro
    depends_on:
      - postgres
      - redis

volumes:
  pg_data:
```

`infra/nginx/nginx.conf`:
```nginx
server {
    listen 80;
    client_max_body_size 50m;

    location /api/clinical/ {
        proxy_pass http://host.docker.internal:8081/api/clinical/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
    }

    location /api/ai/ {
        proxy_pass http://host.docker.internal:8082/api/ai/;
        proxy_set_header Host $host;
        proxy_buffering off;
        proxy_cache off;
        proxy_read_timeout 300s;
    }

    location / {
        proxy_pass http://host.docker.internal:5173/;
        proxy_set_header Host $host;
    }
}
```

- [ ] **Step 3: Create `core-service/pom.xml`**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.5</version>
        <relativePath/>
    </parent>
    <groupId>com.yfx</groupId>
    <artifactId>core-service</artifactId>
    <version>0.1.0-SNAPSHOT</version>
    <name>core-service</name>
    <properties>
        <java.version>17</java.version>
    </properties>
    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-actuator</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-database-postgresql</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>com.h2database</groupId>
            <artifactId>h2</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 4: Write failing test `ClinicalApplicationTests.java`**

```java
package com.yfx.clinical;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ClinicalApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthEndpointReturnsOk() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
```

- [ ] **Step 5: Run test to verify it fails**

Run: `mvn -f core-service/pom.xml test -Dtest=ClinicalApplicationTests`
Expected: FAIL (missing `ClinicalApplication`, configs, and health controller).

- [ ] **Step 6: Create `ClinicalApplication.java`, `HealthController.java`, `application.yml`, and `application-test.yml`**

`core-service/src/main/java/com/yfx/clinical/ClinicalApplication.java`:
```java
package com.yfx.clinical;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ClinicalApplication {
    public static void main(String[] args) {
        SpringApplication.run(ClinicalApplication.class, args);
    }
}
```

`core-service/src/main/java/com/yfx/clinical/internal/HealthController.java`:
```java
package com.yfx.clinical.internal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/clinical/v1")
public class HealthController {
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "core-service");
    }
}
```

`core-service/src/main/resources/application.yml`:
```yaml
server:
  port: 8081

spring:
  application:
    name: core-service
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/yfx_platform?currentSchema=clinical}
    username: ${SPRING_DATASOURCE_USERNAME:yfx}
    password: ${SPRING_DATASOURCE_PASSWORD:yfx_dev_pass}
  jpa:
    hibernate:
      ddl-auto: validate
    properties:
      hibernate:
        default_schema: clinical
  flyway:
    enabled: true
    schemas: clinical
    default-schema: clinical
    create-schemas: true

yfx:
  internal:
    service-token: ${YFX_INTERNAL_TOKEN:dev-internal-token-change-me}
```

`core-service/src/test/resources/application-test.yml`:
```yaml
spring:
  datasource:
    url: jdbc:h2:mem:yfx_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;INIT=CREATE SCHEMA IF NOT EXISTS clinical
    driver-class-name: org.h2.Driver
    username: sa
    password:
  jpa:
    hibernate:
      ddl-auto: validate
    properties:
      hibernate:
        default_schema: clinical
  flyway:
    enabled: true
    schemas: clinical
    default-schema: clinical
    create-schemas: true

yfx:
  internal:
    service-token: test-internal-token
```

- [ ] **Step 7: Run test to verify it passes and commit**

Run: `mvn -f core-service/pom.xml test -Dtest=ClinicalApplicationTests`
Expected: PASS

```bash
git add .gitignore infra/ core-service/
git commit -m "chore: bootstrap infra stack and core-service skeleton"
```

---

### Task 2: Flyway `clinical` Schema Migrations & Seed Metabolic Templates

**Files:**
- Create: `core-service/src/main/resources/db/migration/V1__init_clinical_schema.sql`
- Create: `core-service/src/main/resources/db/migration/V2__seed_metabolic_diseases.sql`
- Test: `core-service/src/test/java/com/yfx/clinical/MigrationSmokeTest.java`

**Interfaces:**
- Produces: PostgreSQL/H2-compatible `clinical` schema tables:
  `disease_template`, `metric_definition`, `metric_code_mapping`, `followup_plan_template`, `raw_clinical_event`, `enrichment_review_queue`, `patient_profile`, `patient_enrollment`, `metric_record`, `disease_feature_snapshot`, `alert_event`, `intervention_draft`, `research_project`, `research_crf_template`, `research_subject`, `research_crf_record`, `research_audit_log`, `internal_access_audit`.

- [ ] **Step 1: Write failing `MigrationSmokeTest.java`**

```java
package com.yfx.clinical;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class MigrationSmokeTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void metabolicDiseaseTemplatesAndMetricsAreSeeded() {
        Integer diseaseCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM clinical.disease_template WHERE code IN ('T2DM', 'HTN')",
                Integer.class);
        Integer metricCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM clinical.metric_definition",
                Integer.class);
        Integer mappingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM clinical.metric_code_mapping",
                Integer.class);

        assertThat(diseaseCount).isEqualTo(2);
        assertThat(metricCount).isGreaterThanOrEqualTo(6);
        assertThat(mappingCount).isGreaterThanOrEqualTo(5);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -f core-service/pom.xml test -Dtest=MigrationSmokeTest`
Expected: FAIL (`Table "DISEASE_TEMPLATE" not found`).

- [ ] **Step 3: Write `V1__init_clinical_schema.sql`**

Note: Use standard `TEXT` / `VARCHAR` for JSON payloads in DDL with `CHECK` or application serialization so the exact same migration runs identically on PostgreSQL 16 and H2 `MODE=PostgreSQL`.

```sql
CREATE TABLE clinical.disease_template (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL,
    version VARCHAR(32) NOT NULL DEFAULT '1.0.0',
    skill_key VARCHAR(64) NOT NULL,
    screening_rules_json TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.metric_definition (
    id BIGSERIAL PRIMARY KEY,
    disease_id BIGINT NOT NULL REFERENCES clinical.disease_template(id),
    code VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    unit VARCHAR(32) NOT NULL,
    normal_min DOUBLE PRECISION,
    normal_max DOUBLE PRECISION,
    warn_low DOUBLE PRECISION,
    warn_high DOUBLE PRECISION,
    critical_low DOUBLE PRECISION,
    critical_high DOUBLE PRECISION,
    trend_rule_json TEXT,
    UNIQUE (disease_id, code)
);

CREATE TABLE clinical.metric_code_mapping (
    id BIGSERIAL PRIMARY KEY,
    source_system VARCHAR(64) NOT NULL,
    external_code VARCHAR(64) NOT NULL,
    external_name VARCHAR(128),
    standard_metric_code VARCHAR(64) NOT NULL,
    source_unit VARCHAR(32) NOT NULL,
    target_unit VARCHAR(32) NOT NULL,
    conversion_factor DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    UNIQUE (source_system, external_code, source_unit)
);

CREATE TABLE clinical.followup_plan_template (
    id BIGSERIAL PRIMARY KEY,
    disease_id BIGINT NOT NULL REFERENCES clinical.disease_template(id),
    plan_name VARCHAR(128) NOT NULL,
    schedule_rules_json TEXT NOT NULL,
    check_items_json TEXT NOT NULL
);

CREATE TABLE clinical.patient_profile (
    id BIGSERIAL PRIMARY KEY,
    patient_no VARCHAR(64) NOT NULL UNIQUE,
    patient_pseudo_id VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL,
    gender VARCHAR(16) NOT NULL,
    birth_date DATE NOT NULL,
    phone_masked VARCHAR(32),
    baseline_json TEXT NOT NULL DEFAULT '{}',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.raw_clinical_event (
    id BIGSERIAL PRIMARY KEY,
    source_system VARCHAR(64) NOT NULL,
    external_event_id VARCHAR(128) NOT NULL,
    patient_ref VARCHAR(64) NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    payload_json TEXT NOT NULL,
    raw_text TEXT,
    process_status VARCHAR(32) NOT NULL DEFAULT 'RECEIVED',
    received_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (source_system, external_event_id)
);

CREATE TABLE clinical.enrichment_review_queue (
    id BIGSERIAL PRIMARY KEY,
    raw_event_id BIGINT NOT NULL REFERENCES clinical.raw_clinical_event(id),
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    disease_code VARCHAR(32) NOT NULL,
    proposed_payload_json TEXT NOT NULL,
    inferred_tags_json TEXT NOT NULL DEFAULT '[]',
    confidence DOUBLE PRECISION NOT NULL,
    evidence_excerpt TEXT,
    review_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    reviewed_by VARCHAR(64),
    reviewed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.patient_enrollment (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    disease_id BIGINT NOT NULL REFERENCES clinical.disease_template(id),
    doctor_id VARCHAR(64) NOT NULL,
    custom_targets_json TEXT NOT NULL DEFAULT '{}',
    screening_status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    screening_reason VARCHAR(256),
    enrolled_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (patient_id, disease_id)
);

CREATE TABLE clinical.metric_record (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    disease_id BIGINT NOT NULL REFERENCES clinical.disease_template(id),
    raw_event_id BIGINT REFERENCES clinical.raw_clinical_event(id),
    metric_code VARCHAR(64) NOT NULL,
    value_num DOUBLE PRECISION NOT NULL,
    unit VARCHAR(32) NOT NULL,
    context_tags_json TEXT NOT NULL DEFAULT '{}',
    measured_at TIMESTAMP NOT NULL,
    source VARCHAR(32) NOT NULL,
    processed_by VARCHAR(32) NOT NULL DEFAULT 'RULE',
    dedup_key VARCHAR(160) NOT NULL UNIQUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.disease_feature_snapshot (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    disease_id BIGINT NOT NULL REFERENCES clinical.disease_template(id),
    window_days INTEGER NOT NULL,
    metrics_summary_json TEXT NOT NULL,
    derived_tags_json TEXT NOT NULL DEFAULT '[]',
    risk_level VARCHAR(32) NOT NULL DEFAULT 'LOW',
    computed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (patient_id, disease_id, window_days)
);

CREATE TABLE clinical.alert_event (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    disease_id BIGINT NOT NULL REFERENCES clinical.disease_template(id),
    metric_record_id BIGINT NOT NULL REFERENCES clinical.metric_record(id),
    severity VARCHAR(32) NOT NULL,
    rule_code VARCHAR(64) NOT NULL,
    message VARCHAR(512) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    handled_by VARCHAR(64),
    handled_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.intervention_draft (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    disease_id BIGINT NOT NULL REFERENCES clinical.disease_template(id),
    source_run_id VARCHAR(64),
    draft_type VARCHAR(32) NOT NULL,
    content_json TEXT NOT NULL,
    citations_json TEXT NOT NULL DEFAULT '[]',
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    reviewed_by VARCHAR(64),
    reviewed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.research_project (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(256) NOT NULL,
    disease_code VARCHAR(32) NOT NULL,
    pi_doctor_id VARCHAR(64) NOT NULL,
    irb_approval_no VARCHAR(64) NOT NULL,
    study_type VARCHAR(32) NOT NULL,
    criteria_json TEXT NOT NULL DEFAULT '{}',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.research_crf_template (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES clinical.research_project(id),
    disease_code VARCHAR(32) NOT NULL,
    visit_windows_json TEXT NOT NULL,
    variables_schema_json TEXT NOT NULL
);

CREATE TABLE clinical.research_subject (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES clinical.research_project(id),
    subject_code VARCHAR(32) NOT NULL,
    patient_id BIGINT NOT NULL REFERENCES clinical.patient_profile(id),
    group_arm VARCHAR(64) NOT NULL DEFAULT 'UNASSIGNED',
    inclusion_status VARCHAR(32) NOT NULL DEFAULT 'INCLUDED',
    enrolled_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (project_id, subject_code),
    UNIQUE (project_id, patient_id)
);

CREATE TABLE clinical.research_crf_record (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES clinical.research_project(id),
    subject_id BIGINT NOT NULL REFERENCES clinical.research_subject(id),
    visit_code VARCHAR(32) NOT NULL,
    values_json TEXT NOT NULL,
    provenance_json TEXT NOT NULL DEFAULT '{}',
    qc_status VARCHAR(32) NOT NULL DEFAULT 'AUTO_FILLED',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (project_id, subject_id, visit_code)
);

CREATE TABLE clinical.research_audit_log (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES clinical.research_project(id),
    actor_id VARCHAR(64) NOT NULL,
    action VARCHAR(32) NOT NULL,
    params_json TEXT NOT NULL DEFAULT '{}',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical.internal_access_audit (
    id BIGSERIAL PRIMARY KEY,
    actor_role VARCHAR(32) NOT NULL,
    actor_id VARCHAR(64) NOT NULL,
    endpoint VARCHAR(256) NOT NULL,
    target_patient_id BIGINT,
    accessed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```

- [ ] **Step 4: Write `V2__seed_metabolic_diseases.sql`**

```sql
INSERT INTO clinical.disease_template (code, name, version, skill_key, screening_rules_json, status)
VALUES
('T2DM', '2型糖尿病', '1.0.0', 'disease-t2dm', '{"icd10Prefixes":["E11"],"autoMetrics":[{"code":"hba1c","gte":6.5},{"code":"fasting_glucose","gte":7.0}]}', 'ACTIVE'),
('HTN', '原发性高血压', '1.0.0', 'disease-htn', '{"icd10Prefixes":["I10"],"autoMetrics":[{"code":"sbp","gte":140},{"code":"dbp","gte":90}]}', 'ACTIVE');

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'fasting_glucose', '空腹血糖', 'mmol/L', 3.9, 6.1, 3.9, 7.0, 3.0, 16.7, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'postprandial_glucose', '餐后2小时血糖', 'mmol/L', 4.4, 7.8, 3.9, 10.0, 3.0, 16.7, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'hba1c', '糖化血红蛋白', '%', 4.0, 6.0, NULL, 7.0, NULL, 10.0, '{"consecutiveHigh":2,"windowDays":180}'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'sbp', '收缩压', 'mmHg', 90, 120, 90, 140, 80, 180, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'HTN';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'dbp', '舒张压', 'mmHg', 60, 80, 60, 90, 50, 110, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'HTN';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'heart_rate', '静息心率', 'bpm', 60, 100, 50, 100, 40, 130, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'HTN';

INSERT INTO clinical.metric_code_mapping (source_system, external_code, external_name, standard_metric_code, source_unit, target_unit, conversion_factor)
VALUES
('HIS_LIS', 'FBG', '空腹血糖', 'fasting_glucose', 'mmol/L', 'mmol/L', 1.0),
('HIS_LIS', 'GLU0', '空腹静脉血糖(mg/dL)', 'fasting_glucose', 'mg/dL', 'mmol/L', 0.0555),
('HIS_LIS', 'PBG2H', '餐后2小时血糖', 'postprandial_glucose', 'mmol/L', 'mmol/L', 1.0),
('HIS_LIS', 'GHB', '糖化血红蛋白', 'hba1c', '%', '%', 1.0),
('HOME_DEVICE', 'BP_SYS', '家用血压计收缩压', 'sbp', 'mmHg', 'mmHg', 1.0),
('HOME_DEVICE', 'BP_DIA', '家用血压计舒张压', 'dbp', 'mmHg', 'mmHg', 1.0);

INSERT INTO clinical.followup_plan_template (disease_id, plan_name, schedule_rules_json, check_items_json)
SELECT id, 'T2DM常规居家随访方案', '{"dailyMetrics":["fasting_glucose"],"weeklyMetrics":["postprandial_glucose"],"quarterlyLab":["hba1c"]}', '["空腹血糖每日打卡","每3个月复查HbA1c"]'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.followup_plan_template (disease_id, plan_name, schedule_rules_json, check_items_json)
SELECT id, 'HTN常规居家随访方案', '{"dailyMetrics":["sbp","dbp"],"weeklyMetrics":["heart_rate"],"quarterlyLab":[]}', '["早晚静息血压打卡","低盐饮食宣教"]'
FROM clinical.disease_template WHERE code = 'HTN';
```

- [ ] **Step 5: Run test to verify it passes and commit**

Run: `mvn -f core-service/pom.xml test -Dtest=MigrationSmokeTest`
Expected: PASS

```bash
git add core-service/src/main/resources/db/migration/ core-service/src/test/java/com/yfx/clinical/MigrationSmokeTest.java
git commit -m "feat(core): add clinical Flyway schema and metabolic disease seeds"
```

---

### Task 3: Disease Template, Metric Code Mapping & Unit Normalization

**Files:**
- Create: `core-service/src/main/java/com/yfx/clinical/disease/DiseaseTemplate.java`
- Create: `core-service/src/main/java/com/yfx/clinical/disease/MetricDefinition.java`
- Create: `core-service/src/main/java/com/yfx/clinical/disease/MetricCodeMapping.java`
- Create: `core-service/src/main/java/com/yfx/clinical/disease/DiseaseTemplateRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/disease/MetricDefinitionRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/disease/MetricCodeMappingRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/disease/MetricNormalizationService.java`
- Create: `core-service/src/main/java/com/yfx/clinical/disease/DiseaseController.java`
- Test: `core-service/src/test/java/com/yfx/clinical/disease/MetricNormalizationServiceTest.java`

**Interfaces:**
- Produces: `MetricNormalizationService.normalize(String sourceSystem, String externalCode, String sourceUnit, double rawValue) -> NormalizedMetric(String standardCode, double value, String unit)`, `DiseaseController` (`/api/clinical/v1/diseases`).

- [ ] **Step 1: Write failing `MetricNormalizationServiceTest.java`**

```java
package com.yfx.clinical.disease;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@SpringBootTest
@ActiveProfiles("test")
class MetricNormalizationServiceTest {

    @Autowired
    private MetricNormalizationService normalizationService;

    @Test
    void convertsMgPerDlGlucoseToMmolPerL() {
        var result = normalizationService.normalize("HIS_LIS", "GLU0", "mg/dL", 126.0);
        assertThat(result.standardMetricCode()).isEqualTo("fasting_glucose");
        assertThat(result.unit()).isEqualTo("mmol/L");
        assertThat(result.value()).isCloseTo(6.993, within(0.01));
    }

    @Test
    void returnsIdentityWhenAlreadyStandardCode() {
        var result = normalizationService.normalize("PATIENT_APP", "sbp", "mmHg", 138.0);
        assertThat(result.standardMetricCode()).isEqualTo("sbp");
        assertThat(result.unit()).isEqualTo("mmHg");
        assertThat(result.value()).isEqualTo(138.0);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -f core-service/pom.xml test -Dtest=MetricNormalizationServiceTest`
Expected: FAIL (`MetricNormalizationService cannot be resolved`).

- [ ] **Step 3: Implement JPA entities, repositories, `MetricNormalizationService`, and `DiseaseController`**

`DiseaseTemplate.java`:
```java
package com.yfx.clinical.disease;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "disease_template", schema = "clinical")
public class DiseaseTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String code;
    @Column(nullable = false)
    private String name;
    @Column(nullable = false)
    private String version;
    @Column(name = "skill_key", nullable = false)
    private String skillKey;
    @Column(name = "screening_rules_json", nullable = false)
    private String screeningRulesJson;
    @Column(nullable = false)
    private String status;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    public String getSkillKey() { return skillKey; }
    public void setSkillKey(String skillKey) { this.skillKey = skillKey; }
    public String getScreeningRulesJson() { return screeningRulesJson; }
    public void setScreeningRulesJson(String screeningRulesJson) { this.screeningRulesJson = screeningRulesJson; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
```

`MetricDefinition.java`:
```java
package com.yfx.clinical.disease;

import jakarta.persistence.*;

@Entity
@Table(name = "metric_definition", schema = "clinical")
public class MetricDefinition {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;
    @Column(nullable = false)
    private String code;
    @Column(nullable = false)
    private String name;
    @Column(nullable = false)
    private String unit;
    @Column(name = "normal_min")
    private Double normalMin;
    @Column(name = "normal_max")
    private Double normalMax;
    @Column(name = "warn_low")
    private Double warnLow;
    @Column(name = "warn_high")
    private Double warnHigh;
    @Column(name = "critical_low")
    private Double criticalLow;
    @Column(name = "critical_high")
    private Double criticalHigh;
    @Column(name = "trend_rule_json")
    private String trendRuleJson;

    public Long getId() { return id; }
    public Long getDiseaseId() { return diseaseId; }
    public void setDiseaseId(Long diseaseId) { this.diseaseId = diseaseId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public Double getNormalMin() { return normalMin; }
    public void setNormalMin(Double normalMin) { this.normalMin = normalMin; }
    public Double getNormalMax() { return normalMax; }
    public void setNormalMax(Double normalMax) { this.normalMax = normalMax; }
    public Double getWarnLow() { return warnLow; }
    public void setWarnLow(Double warnLow) { this.warnLow = warnLow; }
    public Double getWarnHigh() { return warnHigh; }
    public void setWarnHigh(Double warnHigh) { this.warnHigh = warnHigh; }
    public Double getCriticalLow() { return criticalLow; }
    public void setCriticalLow(Double criticalLow) { this.criticalLow = criticalLow; }
    public Double getCriticalHigh() { return criticalHigh; }
    public void setCriticalHigh(Double criticalHigh) { this.criticalHigh = criticalHigh; }
    public String getTrendRuleJson() { return trendRuleJson; }
    public void setTrendRuleJson(String trendRuleJson) { this.trendRuleJson = trendRuleJson; }
}
```

`MetricCodeMapping.java`:
```java
package com.yfx.clinical.disease;

import jakarta.persistence.*;

@Entity
@Table(name = "metric_code_mapping", schema = "clinical")
public class MetricCodeMapping {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "source_system", nullable = false)
    private String sourceSystem;
    @Column(name = "external_code", nullable = false)
    private String externalCode;
    @Column(name = "external_name")
    private String externalName;
    @Column(name = "standard_metric_code", nullable = false)
    private String standardMetricCode;
    @Column(name = "source_unit", nullable = false)
    private String sourceUnit;
    @Column(name = "target_unit", nullable = false)
    private String targetUnit;
    @Column(name = "conversion_factor", nullable = false)
    private Double conversionFactor = 1.0;

    public Long getId() { return id; }
    public String getSourceSystem() { return sourceSystem; }
    public String getExternalCode() { return externalCode; }
    public String getStandardMetricCode() { return standardMetricCode; }
    public String getSourceUnit() { return sourceUnit; }
    public String getTargetUnit() { return targetUnit; }
    public Double getConversionFactor() { return conversionFactor; }
}
```

Repositories:
```java
// DiseaseTemplateRepository.java
package com.yfx.clinical.disease;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface DiseaseTemplateRepository extends JpaRepository<DiseaseTemplate, Long> {
    Optional<DiseaseTemplate> findByCode(String code);
}

// MetricDefinitionRepository.java
package com.yfx.clinical.disease;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface MetricDefinitionRepository extends JpaRepository<MetricDefinition, Long> {
    List<MetricDefinition> findByDiseaseId(Long diseaseId);
    Optional<MetricDefinition> findByDiseaseIdAndCode(Long diseaseId, String code);
}

// MetricCodeMappingRepository.java
package com.yfx.clinical.disease;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface MetricCodeMappingRepository extends JpaRepository<MetricCodeMapping, Long> {
    Optional<MetricCodeMapping> findBySourceSystemAndExternalCodeAndSourceUnit(
            String sourceSystem, String externalCode, String sourceUnit);
}
```

`MetricNormalizationService.java`:
```java
package com.yfx.clinical.disease;

import org.springframework.stereotype.Service;

@Service
public class MetricNormalizationService {

    public record NormalizedMetric(String standardMetricCode, double value, String unit) {}

    private final MetricCodeMappingRepository mappingRepository;

    public MetricNormalizationService(MetricCodeMappingRepository mappingRepository) {
        this.mappingRepository = mappingRepository;
    }

    public NormalizedMetric normalize(String sourceSystem, String externalCode, String sourceUnit, double rawValue) {
        return mappingRepository
                .findBySourceSystemAndExternalCodeAndSourceUnit(sourceSystem, externalCode, sourceUnit)
                .map(m -> new NormalizedMetric(
                        m.getStandardMetricCode(),
                        Math.round(rawValue * m.getConversionFactor() * 1000.0) / 1000.0,
                        m.getTargetUnit()))
                .orElseGet(() -> new NormalizedMetric(externalCode, rawValue, sourceUnit));
    }
}
```

`DiseaseController.java`:
```java
package com.yfx.clinical.disease;

import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/clinical/v1/diseases")
public class DiseaseController {
    private final DiseaseTemplateRepository diseaseRepo;
    private final MetricDefinitionRepository metricDefRepo;

    public DiseaseController(DiseaseTemplateRepository diseaseRepo, MetricDefinitionRepository metricDefRepo) {
        this.diseaseRepo = diseaseRepo;
        this.metricDefRepo = metricDefRepo;
    }

    @GetMapping
    public List<DiseaseTemplate> listDiseases() {
        return diseaseRepo.findAll();
    }

    @PostMapping
    public DiseaseTemplate createDisease(@RequestBody DiseaseTemplate template) {
        return diseaseRepo.save(template);
    }

    @GetMapping("/{code}/metrics")
    public Map<String, Object> getDiseaseMetrics(@PathVariable String code) {
        DiseaseTemplate disease = diseaseRepo.findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease code: " + code));
        return Map.of("disease", disease, "metrics", metricDefRepo.findByDiseaseId(disease.getId()));
    }
}
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `mvn -f core-service/pom.xml test -Dtest=MetricNormalizationServiceTest`
Expected: PASS

```bash
git add core-service/src/main/java/com/yfx/clinical/disease/ core-service/src/test/java/com/yfx/clinical/disease/
git commit -m "feat(core): add disease templates and metric normalization service"
```

---

### Task 4: Patient Profile, Screening Candidates & Specialty Enrollment

**Files (Global MVC Layered Structure + Alibaba Java Guidelines + Chinese Javadoc):**
- Create: `core-service/src/main/java/com/yfx/clinical/entity/PatientProfile.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/PatientEnrollment.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/PatientProfileRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/PatientEnrollmentRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/service/PatientEnrollmentService.java` (interface)
- Create: `core-service/src/main/java/com/yfx/clinical/service/impl/PatientEnrollmentServiceImpl.java`
- Create: `core-service/src/main/java/com/yfx/clinical/dto/CreatePatientRequest.java`, `EnrollPatientRequest.java`, `ConfirmEnrollmentRequest.java`
- Create: `core-service/src/main/java/com/yfx/clinical/controller/PatientController.java`
- Test: `core-service/src/test/java/com/yfx/clinical/service/PatientEnrollmentServiceTest.java`, `core-service/src/test/java/com/yfx/clinical/controller/PatientControllerTest.java`

**Interfaces:**
- Consumes: `DiseaseTemplateRepository.findByCode(String)`
- Produces: `PatientEnrollmentService.createPatient(...)`, `screenCandidateByIcd10(Long patientId, String icd10Code, String doctorId)`, `confirmEnrollment(Long enrollmentId, String customTargetsJson)`, `PatientController` (`/api/clinical/v1/patients`).

- [ ] **Step 1: Write failing `PatientEnrollmentServiceTest.java`**

```java
package com.yfx.clinical.patient;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PatientEnrollmentServiceTest {

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Test
    void screensIcd10AsCandidateAndConfirmsWithCustomTargets() {
        var patient = enrollmentService.createPatient(
                "P-2026-001", "张测试", "M", LocalDate.of(1960, 5, 12), "138****0001", "{}");
        assertThat(patient.getPatientPseudoId()).startsWith("PSEUDO-");

        var candidates = enrollmentService.screenCandidateByIcd10(patient.getId(), "E11.9", "DOC-1");
        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).getScreeningStatus()).isEqualTo("CANDIDATE");

        var active = enrollmentService.confirmEnrollment(candidates.get(0).getId(), "{\"hba1c_max\":7.5}");
        assertThat(active.getScreeningStatus()).isEqualTo("ACTIVE");
        assertThat(active.getCustomTargetsJson()).contains("7.5");
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -f core-service/pom.xml test -Dtest=PatientEnrollmentServiceTest`
Expected: FAIL (`PatientEnrollmentService cannot be resolved`).

- [ ] **Step 3: Implement patient entities, repositories, service, and controller**

`PatientProfile.java`:
```java
package com.yfx.clinical.patient;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "patient_profile", schema = "clinical")
public class PatientProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_no", nullable = false, unique = true)
    private String patientNo;
    @Column(name = "patient_pseudo_id", nullable = false, unique = true)
    private String patientPseudoId;
    @Column(nullable = false)
    private String name;
    @Column(nullable = false)
    private String gender;
    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;
    @Column(name = "phone_masked")
    private String phoneMasked;
    @Column(name = "baseline_json", nullable = false)
    private String baselineJson = "{}";
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public String getPatientNo() { return patientNo; }
    public void setPatientNo(String patientNo) { this.patientNo = patientNo; }
    public String getPatientPseudoId() { return patientPseudoId; }
    public void setPatientPseudoId(String patientPseudoId) { this.patientPseudoId = patientPseudoId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate birthDate) { this.birthDate = birthDate; }
    public String getPhoneMasked() { return phoneMasked; }
    public void setPhoneMasked(String phoneMasked) { this.phoneMasked = phoneMasked; }
    public String getBaselineJson() { return baselineJson; }
    public void setBaselineJson(String baselineJson) { this.baselineJson = baselineJson; }
}
```

`PatientEnrollment.java`:
```java
package com.yfx.clinical.patient;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "patient_enrollment", schema = "clinical")
public class PatientEnrollment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;
    @Column(name = "doctor_id", nullable = false)
    private String doctorId;
    @Column(name = "custom_targets_json", nullable = false)
    private String customTargetsJson = "{}";
    @Column(name = "screening_status", nullable = false)
    private String screeningStatus = "ACTIVE";
    @Column(name = "screening_reason")
    private String screeningReason;
    @Column(name = "enrolled_at", nullable = false)
    private LocalDateTime enrolledAt = LocalDateTime.now();

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public Long getDiseaseId() { return diseaseId; }
    public void setDiseaseId(Long diseaseId) { this.diseaseId = diseaseId; }
    public String getDoctorId() { return doctorId; }
    public void setDoctorId(String doctorId) { this.doctorId = doctorId; }
    public String getCustomTargetsJson() { return customTargetsJson; }
    public void setCustomTargetsJson(String customTargetsJson) { this.customTargetsJson = customTargetsJson; }
    public String getScreeningStatus() { return screeningStatus; }
    public void setScreeningStatus(String screeningStatus) { this.screeningStatus = screeningStatus; }
    public String getScreeningReason() { return screeningReason; }
    public void setScreeningReason(String screeningReason) { this.screeningReason = screeningReason; }
}
```

Repositories:
```java
// PatientProfileRepository.java
package com.yfx.clinical.patient;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface PatientProfileRepository extends JpaRepository<PatientProfile, Long> {
    Optional<PatientProfile> findByPatientNo(String patientNo);
    Optional<PatientProfile> findByPatientPseudoId(String patientPseudoId);
}

// PatientEnrollmentRepository.java
package com.yfx.clinical.patient;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface PatientEnrollmentRepository extends JpaRepository<PatientEnrollment, Long> {
    Optional<PatientEnrollment> findByPatientIdAndDiseaseId(Long patientId, Long diseaseId);
    List<PatientEnrollment> findByPatientId(Long patientId);
    List<PatientEnrollment> findByScreeningStatus(String screeningStatus);
}
```

`PatientEnrollmentService.java`:
```java
package com.yfx.clinical.patient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.disease.DiseaseTemplate;
import com.yfx.clinical.disease.DiseaseTemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class PatientEnrollmentService {
    private final PatientProfileRepository profileRepo;
    private final PatientEnrollmentRepository enrollmentRepo;
    private final DiseaseTemplateRepository diseaseRepo;
    private final ObjectMapper objectMapper;

    public PatientEnrollmentService(
            PatientProfileRepository profileRepo,
            PatientEnrollmentRepository enrollmentRepo,
            DiseaseTemplateRepository diseaseRepo,
            ObjectMapper objectMapper) {
        this.profileRepo = profileRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.diseaseRepo = diseaseRepo;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PatientProfile createPatient(String patientNo, String name, String gender, LocalDate birthDate,
                                        String phoneMasked, String baselineJson) {
        return profileRepo.findByPatientNo(patientNo).orElseGet(() -> {
            PatientProfile p = new PatientProfile();
            p.setPatientNo(patientNo);
            p.setPatientPseudoId("PSEUDO-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase());
            p.setName(name);
            p.setGender(gender);
            p.setBirthDate(birthDate);
            p.setPhoneMasked(phoneMasked);
            p.setBaselineJson(baselineJson == null ? "{}" : baselineJson);
            return profileRepo.save(p);
        });
    }

    @Transactional
    public List<PatientEnrollment> screenCandidateByIcd10(Long patientId, String icd10Code, String doctorId) {
        List<PatientEnrollment> created = new ArrayList<>();
        for (DiseaseTemplate dt : diseaseRepo.findAll()) {
            if (!"ACTIVE".equals(dt.getStatus())) continue;
            if (matchesIcdPrefix(dt.getScreeningRulesJson(), icd10Code)) {
                var existing = enrollmentRepo.findByPatientIdAndDiseaseId(patientId, dt.getId());
                if (existing.isEmpty()) {
                    PatientEnrollment pe = new PatientEnrollment();
                    pe.setPatientId(patientId);
                    pe.setDiseaseId(dt.getId());
                    pe.setDoctorId(doctorId);
                    pe.setScreeningStatus("CANDIDATE");
                    pe.setScreeningReason("Matched ICD-10: " + icd10Code);
                    created.add(enrollmentRepo.save(pe));
                }
            }
        }
        return created;
    }

    @Transactional
    public PatientEnrollment enrollDirect(Long patientId, String diseaseCode, String doctorId, String customTargetsJson) {
        DiseaseTemplate dt = diseaseRepo.findByCode(diseaseCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease: " + diseaseCode));
        return enrollmentRepo.findByPatientIdAndDiseaseId(patientId, dt.getId())
                .orElseGet(() -> {
                    PatientEnrollment pe = new PatientEnrollment();
                    pe.setPatientId(patientId);
                    pe.setDiseaseId(dt.getId());
                    pe.setDoctorId(doctorId);
                    pe.setScreeningStatus("ACTIVE");
                    pe.setCustomTargetsJson(customTargetsJson == null ? "{}" : customTargetsJson);
                    return enrollmentRepo.save(pe);
                });
    }

    @Transactional
    public PatientEnrollment confirmEnrollment(Long enrollmentId, String customTargetsJson) {
        PatientEnrollment pe = enrollmentRepo.findById(enrollmentId)
                .orElseThrow(() -> new IllegalArgumentException("Enrollment not found: " + enrollmentId));
        pe.setScreeningStatus("ACTIVE");
        if (customTargetsJson != null && !customTargetsJson.isBlank()) {
            pe.setCustomTargetsJson(customTargetsJson);
        }
        return enrollmentRepo.save(pe);
    }

    private boolean matchesIcdPrefix(String rulesJson, String icd10Code) {
        try {
            JsonNode root = objectMapper.readTree(rulesJson);
            JsonNode prefixes = root.path("icd10Prefixes");
            if (prefixes.isArray()) {
                for (JsonNode p : prefixes) {
                    if (icd10Code.startsWith(p.asText())) return true;
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
```

`PatientController.java`:
```java
package com.yfx.clinical.patient;

import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/clinical/v1/patients")
public class PatientController {
    private final PatientProfileRepository profileRepo;
    private final PatientEnrollmentRepository enrollmentRepo;
    private final PatientEnrollmentService enrollmentService;

    public record CreatePatientRequest(String patientNo, String name, String gender, LocalDate birthDate,
                                       String phoneMasked, String baselineJson) {}
    public record EnrollRequest(String diseaseCode, String doctorId, String customTargetsJson) {}
    public record ConfirmRequest(String customTargetsJson) {}

    public PatientController(PatientProfileRepository profileRepo,
                             PatientEnrollmentRepository enrollmentRepo,
                             PatientEnrollmentService enrollmentService) {
        this.profileRepo = profileRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.enrollmentService = enrollmentService;
    }

    @GetMapping
    public List<PatientProfile> listPatients() { return profileRepo.findAll(); }

    @PostMapping
    public PatientProfile createPatient(@RequestBody CreatePatientRequest req) {
        return enrollmentService.createPatient(
                req.patientNo(), req.name(), req.gender(), req.birthDate(), req.phoneMasked(), req.baselineJson());
    }

    @GetMapping("/candidates")
    public List<PatientEnrollment> listCandidates() {
        return enrollmentRepo.findByScreeningStatus("CANDIDATE");
    }

    @PostMapping("/{patientId}/enroll")
    public PatientEnrollment enroll(@PathVariable Long patientId, @RequestBody EnrollRequest req) {
        return enrollmentService.enrollDirect(patientId, req.diseaseCode(), req.doctorId(), req.customTargetsJson());
    }

    @PostMapping("/enrollments/{enrollmentId}/confirm")
    public PatientEnrollment confirm(@PathVariable Long enrollmentId, @RequestBody(required = false) ConfirmRequest req) {
        return enrollmentService.confirmEnrollment(enrollmentId, req == null ? null : req.customTargetsJson());
    }
}
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `mvn -f core-service/pom.xml test -Dtest=PatientEnrollmentServiceTest`
Expected: PASS

```bash
git add core-service/src/main/java/com/yfx/clinical/patient/ core-service/src/test/java/com/yfx/clinical/patient/
git commit -m "feat(core): add patient profiles, auto-screening candidates, and enrollment"
```

---

### Task 5: Raw Ingestion, Enrichment Review Queue, Metric Alerting & Feature Snapshots

**Files (Global MVC Layered Structure + Alibaba Java Guidelines + Chinese Javadoc):**
- Create: `core-service/src/main/java/com/yfx/clinical/entity/RawClinicalEvent.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/EnrichmentReviewItem.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/MetricRecord.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/AlertEvent.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/DiseaseFeatureSnapshot.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/RawClinicalEventRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/EnrichmentReviewRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/MetricRecordRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/AlertEventRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/DiseaseFeatureSnapshotRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/service/MetricIngestionService.java` (interface)
- Create: `core-service/src/main/java/com/yfx/clinical/service/impl/MetricIngestionServiceImpl.java`
- Create: `core-service/src/main/java/com/yfx/clinical/dto/RawEventRequest.java`, `DirectMetricRequest.java`, `ReviewDecisionRequest.java`
- Create: `core-service/src/main/java/com/yfx/clinical/controller/IngestionController.java`
- Test: `core-service/src/test/java/com/yfx/clinical/service/MetricIngestionServiceTest.java`

**Interfaces:**
- Consumes: `MetricNormalizationService`, `DiseaseTemplateRepository`, `MetricDefinitionRepository`, `PatientProfileRepository`.
- Produces: `MetricIngestionService.recordRawEvent(...)`, `commitEnrichedMetric(...)`, `flagForReview(...)`, `approveReviewItem(...)`, `recomputeSnapshot(...)`.

- [ ] **Step 1: Write failing `MetricIngestionServiceTest.java`**

```java
package com.yfx.clinical.metric;

import com.yfx.clinical.patient.PatientEnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MetricIngestionServiceTest {

    @Autowired
    private PatientEnrollmentService enrollmentService;
    @Autowired
    private MetricIngestionService ingestionService;
    @Autowired
    private AlertEventRepository alertRepo;
    @Autowired
    private DiseaseFeatureSnapshotRepository snapshotRepo;

    @Test
    void criticalGlucoseTriggersAlertAndUpdatesSnapshotIdempotently() {
        var patient = enrollmentService.createPatient(
                "P-2026-002", "李测试", "F", LocalDate.of(1972, 3, 10), "139****0002", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");

        var raw = ingestionService.recordRawEvent(
                "HIS_LIS", "EVT-1001", patient.getPatientNo(), "LAB", "{\"code\":\"GLU0\",\"val\":320}", null);
        // Same externalEventId is idempotent
        var rawDup = ingestionService.recordRawEvent(
                "HIS_LIS", "EVT-1001", patient.getPatientNo(), "LAB", "{\"code\":\"GLU0\",\"val\":320}", null);
        assertThat(rawDup.getId()).isEqualTo(raw.getId());

        // 320 mg/dL * 0.0555 = 17.76 mmol/L -> CRITICAL (> 16.7)
        var metric = ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", raw.getId(), "HIS_LIS", "GLU0", "mg/dL",
                320.0, LocalDateTime.now(), "HIS_SYNC", "AGENT", "{\"meal\":\"fasting\"}");

        assertThat(metric.getMetricCode()).isEqualTo("fasting_glucose");
        assertThat(metric.getValueNum()).isGreaterThan(16.7);

        var alerts = alertRepo.findByPatientIdAndStatus(patient.getId(), "PENDING");
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).getSeverity()).isEqualTo("CRITICAL");

        var snapshots = snapshotRepo.findByPatientId(patient.getId());
        assertThat(snapshots).isNotEmpty();
        assertThat(snapshots.get(0).getRiskLevel()).isEqualTo("HIGH");
    }

    @Test
    void lowConfidenceEnrichmentGoesToReviewQueueAndApprovesIntoMetricRecord() {
        var patient = enrollmentService.createPatient(
                "P-2026-003", "王测试", "M", LocalDate.of(1968, 8, 22), "137****0003", "{}");
        enrollmentService.enrollDirect(patient.getId(), "HTN", "DOC-1", "{}");

        var raw = ingestionService.recordRawEvent(
                "EMR", "EVT-2001", patient.getPatientNo(), "EMR", "{}", "患者自诉昨夜血压165/98");
        var review = ingestionService.flagForReview(
                raw.getId(), patient.getId(), "HTN",
                "{\"metricCode\":\"sbp\",\"value\":165.0,\"unit\":\"mmHg\"}",
                "[\"清晨高血压疑似\"]", 0.62, "患者自诉昨夜血压165/98");
        assertThat(review.getReviewStatus()).isEqualTo("PENDING");

        var approved = ingestionService.approveReviewItem(review.getId(), "DOC-1", 165.0, "sbp", "mmHg");
        assertThat(approved.getReviewStatus()).isEqualTo("ACCEPTED");
        assertThat(alertRepo.findByPatientIdAndStatus(patient.getId(), "PENDING"))
                .extracting(AlertEvent::getSeverity)
                .contains("WARNING");
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -f core-service/pom.xml test -Dtest=MetricIngestionServiceTest`
Expected: FAIL (`MetricIngestionService cannot be resolved`).

- [ ] **Step 3: Implement ingestion/metric entities, repositories, `MetricIngestionService`, and `IngestionController`**

`RawClinicalEvent.java`:
```java
package com.yfx.clinical.ingestion;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "raw_clinical_event", schema = "clinical")
public class RawClinicalEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "source_system", nullable = false)
    private String sourceSystem;
    @Column(name = "external_event_id", nullable = false)
    private String externalEventId;
    @Column(name = "patient_ref", nullable = false)
    private String patientRef;
    @Column(name = "event_type", nullable = false)
    private String eventType;
    @Column(name = "payload_json", nullable = false)
    private String payloadJson;
    @Column(name = "raw_text")
    private String rawText;
    @Column(name = "process_status", nullable = false)
    private String processStatus = "RECEIVED";
    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public String getSourceSystem() { return sourceSystem; }
    public void setSourceSystem(String sourceSystem) { this.sourceSystem = sourceSystem; }
    public String getExternalEventId() { return externalEventId; }
    public void setExternalEventId(String externalEventId) { this.externalEventId = externalEventId; }
    public String getPatientRef() { return patientRef; }
    public void setPatientRef(String patientRef) { this.patientRef = patientRef; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getPayloadJson() { return payloadJson; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
    public String getRawText() { return rawText; }
    public void setRawText(String rawText) { this.rawText = rawText; }
    public String getProcessStatus() { return processStatus; }
    public void setProcessStatus(String processStatus) { this.processStatus = processStatus; }
}
```

`EnrichmentReviewItem.java`:
```java
package com.yfx.clinical.ingestion;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "enrichment_review_queue", schema = "clinical")
public class EnrichmentReviewItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "raw_event_id", nullable = false)
    private Long rawEventId;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "disease_code", nullable = false)
    private String diseaseCode;
    @Column(name = "proposed_payload_json", nullable = false)
    private String proposedPayloadJson;
    @Column(name = "inferred_tags_json", nullable = false)
    private String inferredTagsJson = "[]";
    @Column(nullable = false)
    private Double confidence;
    @Column(name = "evidence_excerpt")
    private String evidenceExcerpt;
    @Column(name = "review_status", nullable = false)
    private String reviewStatus = "PENDING";
    @Column(name = "reviewed_by")
    private String reviewedBy;
    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    public Long getId() { return id; }
    public Long getRawEventId() { return rawEventId; }
    public void setRawEventId(Long rawEventId) { this.rawEventId = rawEventId; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public String getDiseaseCode() { return diseaseCode; }
    public void setDiseaseCode(String diseaseCode) { this.diseaseCode = diseaseCode; }
    public String getProposedPayloadJson() { return proposedPayloadJson; }
    public void setProposedPayloadJson(String proposedPayloadJson) { this.proposedPayloadJson = proposedPayloadJson; }
    public String getInferredTagsJson() { return inferredTagsJson; }
    public void setInferredTagsJson(String inferredTagsJson) { this.inferredTagsJson = inferredTagsJson; }
    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }
    public String getEvidenceExcerpt() { return evidenceExcerpt; }
    public void setEvidenceExcerpt(String evidenceExcerpt) { this.evidenceExcerpt = evidenceExcerpt; }
    public String getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(String reviewStatus) { this.reviewStatus = reviewStatus; }
    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
}
```

`MetricRecord.java`, `AlertEvent.java`, `DiseaseFeatureSnapshot.java`:
```java
// MetricRecord.java
package com.yfx.clinical.metric;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "metric_record", schema = "clinical")
public class MetricRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;
    @Column(name = "raw_event_id")
    private Long rawEventId;
    @Column(name = "metric_code", nullable = false)
    private String metricCode;
    @Column(name = "value_num", nullable = false)
    private Double valueNum;
    @Column(nullable = false)
    private String unit;
    @Column(name = "context_tags_json", nullable = false)
    private String contextTagsJson = "{}";
    @Column(name = "measured_at", nullable = false)
    private LocalDateTime measuredAt;
    @Column(nullable = false)
    private String source;
    @Column(name = "processed_by", nullable = false)
    private String processedBy = "RULE";
    @Column(name = "dedup_key", nullable = false, unique = true)
    private String dedupKey;

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public Long getDiseaseId() { return diseaseId; }
    public void setDiseaseId(Long diseaseId) { this.diseaseId = diseaseId; }
    public Long getRawEventId() { return rawEventId; }
    public void setRawEventId(Long rawEventId) { this.rawEventId = rawEventId; }
    public String getMetricCode() { return metricCode; }
    public void setMetricCode(String metricCode) { this.metricCode = metricCode; }
    public Double getValueNum() { return valueNum; }
    public void setValueNum(Double valueNum) { this.valueNum = valueNum; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public String getContextTagsJson() { return contextTagsJson; }
    public void setContextTagsJson(String contextTagsJson) { this.contextTagsJson = contextTagsJson; }
    public LocalDateTime getMeasuredAt() { return measuredAt; }
    public void setMeasuredAt(LocalDateTime measuredAt) { this.measuredAt = measuredAt; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getProcessedBy() { return processedBy; }
    public void setProcessedBy(String processedBy) { this.processedBy = processedBy; }
    public String getDedupKey() { return dedupKey; }
    public void setDedupKey(String dedupKey) { this.dedupKey = dedupKey; }
}

// AlertEvent.java
package com.yfx.clinical.metric;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "alert_event", schema = "clinical")
public class AlertEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;
    @Column(name = "metric_record_id", nullable = false)
    private Long metricRecordId;
    @Column(nullable = false)
    private String severity;
    @Column(name = "rule_code", nullable = false)
    private String ruleCode;
    @Column(nullable = false)
    private String message;
    @Column(nullable = false)
    private String status = "PENDING";
    @Column(name = "handled_by")
    private String handledBy;
    @Column(name = "handled_at")
    private LocalDateTime handledAt;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public Long getDiseaseId() { return diseaseId; }
    public void setDiseaseId(Long diseaseId) { this.diseaseId = diseaseId; }
    public Long getMetricRecordId() { return metricRecordId; }
    public void setMetricRecordId(Long metricRecordId) { this.metricRecordId = metricRecordId; }
    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }
    public String getRuleCode() { return ruleCode; }
    public void setRuleCode(String ruleCode) { this.ruleCode = ruleCode; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getHandledBy() { return handledBy; }
    public void setHandledBy(String handledBy) { this.handledBy = handledBy; }
    public LocalDateTime getHandledAt() { return handledAt; }
    public void setHandledAt(LocalDateTime handledAt) { this.handledAt = handledAt; }
}

// DiseaseFeatureSnapshot.java
package com.yfx.clinical.metric;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "disease_feature_snapshot", schema = "clinical")
public class DiseaseFeatureSnapshot {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;
    @Column(name = "window_days", nullable = false)
    private Integer windowDays;
    @Column(name = "metrics_summary_json", nullable = false)
    private String metricsSummaryJson;
    @Column(name = "derived_tags_json", nullable = false)
    private String derivedTagsJson = "[]";
    @Column(name = "risk_level", nullable = false)
    private String riskLevel = "LOW";
    @Column(name = "computed_at", nullable = false)
    private LocalDateTime computedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public Long getDiseaseId() { return diseaseId; }
    public void setDiseaseId(Long diseaseId) { this.diseaseId = diseaseId; }
    public Integer getWindowDays() { return windowDays; }
    public void setWindowDays(Integer windowDays) { this.windowDays = windowDays; }
    public String getMetricsSummaryJson() { return metricsSummaryJson; }
    public void setMetricsSummaryJson(String metricsSummaryJson) { this.metricsSummaryJson = metricsSummaryJson; }
    public String getDerivedTagsJson() { return derivedTagsJson; }
    public void setDerivedTagsJson(String derivedTagsJson) { this.derivedTagsJson = derivedTagsJson; }
    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }
    public LocalDateTime getComputedAt() { return computedAt; }
    public void setComputedAt(LocalDateTime computedAt) { this.computedAt = computedAt; }
}
```

Repositories:
```java
// RawClinicalEventRepository.java
package com.yfx.clinical.ingestion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface RawClinicalEventRepository extends JpaRepository<RawClinicalEvent, Long> {
    Optional<RawClinicalEvent> findBySourceSystemAndExternalEventId(String sourceSystem, String externalEventId);
    List<RawClinicalEvent> findByProcessStatus(String processStatus);
}

// EnrichmentReviewRepository.java
package com.yfx.clinical.ingestion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface EnrichmentReviewRepository extends JpaRepository<EnrichmentReviewItem, Long> {
    List<EnrichmentReviewItem> findByReviewStatus(String reviewStatus);
}

// MetricRecordRepository.java
package com.yfx.clinical.metric;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
public interface MetricRecordRepository extends JpaRepository<MetricRecord, Long> {
    Optional<MetricRecord> findByDedupKey(String dedupKey);
    List<MetricRecord> findByPatientIdAndDiseaseIdAndMeasuredAtAfterOrderByMeasuredAtAsc(
            Long patientId, Long diseaseId, LocalDateTime after);
    List<MetricRecord> findByPatientIdOrderByMeasuredAtDesc(Long patientId);
}

// AlertEventRepository.java
package com.yfx.clinical.metric;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface AlertEventRepository extends JpaRepository<AlertEvent, Long> {
    List<AlertEvent> findByPatientIdAndStatus(Long patientId, String status);
    List<AlertEvent> findByStatusOrderByCreatedAtDesc(String status);
}

// DiseaseFeatureSnapshotRepository.java
package com.yfx.clinical.metric;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface DiseaseFeatureSnapshotRepository extends JpaRepository<DiseaseFeatureSnapshot, Long> {
    Optional<DiseaseFeatureSnapshot> findByPatientIdAndDiseaseIdAndWindowDays(Long patientId, Long diseaseId, Integer windowDays);
    List<DiseaseFeatureSnapshot> findByPatientId(Long patientId);
}
```

`MetricIngestionService.java`:
```java
package com.yfx.clinical.metric;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.disease.*;
import com.yfx.clinical.ingestion.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class MetricIngestionService {
    private final RawClinicalEventRepository rawRepo;
    private final EnrichmentReviewRepository reviewRepo;
    private final DiseaseTemplateRepository diseaseRepo;
    private final MetricDefinitionRepository metricDefRepo;
    private final MetricNormalizationService normalizationService;
    private final MetricRecordRepository metricRepo;
    private final AlertEventRepository alertRepo;
    private final DiseaseFeatureSnapshotRepository snapshotRepo;
    private final ObjectMapper objectMapper;

    public MetricIngestionService(
            RawClinicalEventRepository rawRepo,
            EnrichmentReviewRepository reviewRepo,
            DiseaseTemplateRepository diseaseRepo,
            MetricDefinitionRepository metricDefRepo,
            MetricNormalizationService normalizationService,
            MetricRecordRepository metricRepo,
            AlertEventRepository alertRepo,
            DiseaseFeatureSnapshotRepository snapshotRepo,
            ObjectMapper objectMapper) {
        this.rawRepo = rawRepo;
        this.reviewRepo = reviewRepo;
        this.diseaseRepo = diseaseRepo;
        this.metricDefRepo = metricDefRepo;
        this.normalizationService = normalizationService;
        this.metricRepo = metricRepo;
        this.alertRepo = alertRepo;
        this.snapshotRepo = snapshotRepo;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public RawClinicalEvent recordRawEvent(String sourceSystem, String externalEventId, String patientRef,
                                           String eventType, String payloadJson, String rawText) {
        return rawRepo.findBySourceSystemAndExternalEventId(sourceSystem, externalEventId)
                .orElseGet(() -> {
                    RawClinicalEvent evt = new RawClinicalEvent();
                    evt.setSourceSystem(sourceSystem);
                    evt.setExternalEventId(externalEventId);
                    evt.setPatientRef(patientRef);
                    evt.setEventType(eventType);
                    evt.setPayloadJson(payloadJson == null ? "{}" : payloadJson);
                    evt.setRawText(rawText);
                    evt.setProcessStatus("RECEIVED");
                    return rawRepo.save(evt);
                });
    }

    @Transactional
    public MetricRecord commitEnrichedMetric(Long patientId, String diseaseCode, Long rawEventId,
                                             String sourceSystem, String externalCode, String sourceUnit,
                                             double rawValue, LocalDateTime measuredAt, String source,
                                             String processedBy, String contextTagsJson) {
        DiseaseTemplate disease = diseaseRepo.findByCode(diseaseCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease: " + diseaseCode));
        var norm = normalizationService.normalize(sourceSystem, externalCode, sourceUnit, rawValue);
        String dedupKey = patientId + ":" + disease.getId() + ":" + norm.standardMetricCode() + ":"
                + measuredAt.toString() + ":" + (rawEventId == null ? "DIRECT" : rawEventId);

        return metricRepo.findByDedupKey(dedupKey).orElseGet(() -> {
            MetricRecord rec = new MetricRecord();
            rec.setPatientId(patientId);
            rec.setDiseaseId(disease.getId());
            rec.setRawEventId(rawEventId);
            rec.setMetricCode(norm.standardMetricCode());
            rec.setValueNum(norm.value());
            rec.setUnit(norm.unit());
            rec.setContextTagsJson(contextTagsJson == null ? "{}" : contextTagsJson);
            rec.setMeasuredAt(measuredAt);
            rec.setSource(source);
            rec.setProcessedBy(processedBy);
            rec.setDedupKey(dedupKey);
            MetricRecord saved = metricRepo.save(rec);

            evaluateAlerts(saved, disease.getId());
            recomputeSnapshot(patientId, disease.getId(), 30);
            if (rawEventId != null) {
                rawRepo.findById(rawEventId).ifPresent(r -> {
                    r.setProcessStatus("PROCESSED");
                    rawRepo.save(r);
                });
            }
            return saved;
        });
    }

    @Transactional
    public EnrichmentReviewItem flagForReview(Long rawEventId, Long patientId, String diseaseCode,
                                              String proposedPayloadJson, String inferredTagsJson,
                                              double confidence, String evidenceExcerpt) {
        EnrichmentReviewItem item = new EnrichmentReviewItem();
        item.setRawEventId(rawEventId);
        item.setPatientId(patientId);
        item.setDiseaseCode(diseaseCode);
        item.setProposedPayloadJson(proposedPayloadJson);
        item.setInferredTagsJson(inferredTagsJson == null ? "[]" : inferredTagsJson);
        item.setConfidence(confidence);
        item.setEvidenceExcerpt(evidenceExcerpt);
        item.setReviewStatus("PENDING");
        rawRepo.findById(rawEventId).ifPresent(r -> {
            r.setProcessStatus("NEEDS_REVIEW");
            rawRepo.save(r);
        });
        return reviewRepo.save(item);
    }

    @Transactional
    public EnrichmentReviewItem approveReviewItem(Long reviewId, String reviewerId,
                                                  double confirmedValue, String metricCode, String unit) {
        EnrichmentReviewItem item = reviewRepo.findById(reviewId)
                .orElseThrow(() -> new IllegalArgumentException("Review item not found: " + reviewId));
        item.setReviewStatus("ACCEPTED");
        item.setReviewedBy(reviewerId);
        item.setReviewedAt(LocalDateTime.now());
        reviewRepo.save(item);

        commitEnrichedMetric(item.getPatientId(), item.getDiseaseCode(), item.getRawEventId(),
                "MANUAL_REVIEW", metricCode, unit, confirmedValue, LocalDateTime.now(),
                "REVIEW_CONFIRMED", "DOCTOR", "{}");
        return item;
    }

    private void evaluateAlerts(MetricRecord rec, Long diseaseId) {
        metricDefRepo.findByDiseaseIdAndCode(diseaseId, rec.getMetricCode()).ifPresent(def -> {
            String severity = null;
            String ruleCode = null;
            double v = rec.getValueNum();
            if ((def.getCriticalHigh() != null && v >= def.getCriticalHigh())
                    || (def.getCriticalLow() != null && v <= def.getCriticalLow())) {
                severity = "CRITICAL";
                ruleCode = "THRESHOLD_CRITICAL";
            } else if ((def.getWarnHigh() != null && v >= def.getWarnHigh())
                    || (def.getWarnLow() != null && v <= def.getWarnLow())) {
                severity = "WARNING";
                ruleCode = "THRESHOLD_WARNING";
            }
            if (severity != null) {
                AlertEvent alert = new AlertEvent();
                alert.setPatientId(rec.getPatientId());
                alert.setDiseaseId(diseaseId);
                alert.setMetricRecordId(rec.getId());
                alert.setSeverity(severity);
                alert.setRuleCode(ruleCode);
                alert.setMessage(def.getName() + "异常: " + v + " " + rec.getUnit());
                alertRepo.save(alert);
            }
        });
    }

    @Transactional
    public DiseaseFeatureSnapshot recomputeSnapshot(Long patientId, Long diseaseId, int windowDays) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(windowDays);
        List<MetricRecord> records = metricRepo
                .findByPatientIdAndDiseaseIdAndMeasuredAtAfterOrderByMeasuredAtAsc(patientId, diseaseId, cutoff);

        Map<String, List<Double>> grouped = records.stream().collect(
                Collectors.groupingBy(MetricRecord::getMetricCode,
                        Collectors.mapping(MetricRecord::getValueNum, Collectors.toList())));

        Map<String, Object> summary = new LinkedHashMap<>();
        grouped.forEach((code, vals) -> {
            double avg = vals.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            summary.put(code, Map.of("count", vals.size(), "mean", Math.round(avg * 100.0) / 100.0,
                    "latest", vals.get(vals.size() - 1)));
        });

        List<AlertEvent> pendingAlerts = alertRepo.findByPatientIdAndStatus(patientId, "PENDING");
        String riskLevel = pendingAlerts.stream().anyMatch(a -> "CRITICAL".equals(a.getSeverity()))
                ? "HIGH" : (pendingAlerts.isEmpty() ? "LOW" : "MEDIUM");

        DiseaseFeatureSnapshot snap = snapshotRepo
                .findByPatientIdAndDiseaseIdAndWindowDays(patientId, diseaseId, windowDays)
                .orElseGet(DiseaseFeatureSnapshot::new);
        snap.setPatientId(patientId);
        snap.setDiseaseId(diseaseId);
        snap.setWindowDays(windowDays);
        try {
            snap.setMetricsSummaryJson(objectMapper.writeValueAsString(summary));
        } catch (Exception e) {
            snap.setMetricsSummaryJson("{}");
        }
        snap.setRiskLevel(riskLevel);
        snap.setComputedAt(LocalDateTime.now());
        return snapshotRepo.save(snap);
    }
}
```

`IngestionController.java`:
```java
package com.yfx.clinical.ingestion;

import com.yfx.clinical.metric.*;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/clinical/v1")
public class IngestionController {
    private final MetricIngestionService ingestionService;
    private final EnrichmentReviewRepository reviewRepo;
    private final AlertEventRepository alertRepo;

    public record RawEventRequest(String sourceSystem, String externalEventId, String patientRef,
                                  String eventType, String payloadJson, String rawText) {}
    public record DirectMetricRequest(Long patientId, String diseaseCode, String metricCode,
                                      double value, String unit, LocalDateTime measuredAt) {}
    public record ReviewDecisionRequest(String reviewerId, double confirmedValue, String metricCode, String unit) {}

    public IngestionController(MetricIngestionService ingestionService,
                               EnrichmentReviewRepository reviewRepo,
                               AlertEventRepository alertRepo) {
        this.ingestionService = ingestionService;
        this.reviewRepo = reviewRepo;
        this.alertRepo = alertRepo;
    }

    @PostMapping("/ingestion/events")
    public RawClinicalEvent ingestRaw(@RequestBody RawEventRequest req) {
        return ingestionService.recordRawEvent(
                req.sourceSystem(), req.externalEventId(), req.patientRef(),
                req.eventType(), req.payloadJson(), req.rawText());
    }

    @PostMapping("/metrics/direct")
    public MetricRecord recordDirect(@RequestBody DirectMetricRequest req) {
        return ingestionService.commitEnrichedMetric(
                req.patientId(), req.diseaseCode(), null, "CLINICAL_UI",
                req.metricCode(), req.unit(), req.value(),
                req.measuredAt() == null ? LocalDateTime.now() : req.measuredAt(),
                "MANUAL", "DOCTOR", "{}");
    }

    @GetMapping("/enrichment/reviews")
    public List<EnrichmentReviewItem> pendingReviews() {
        return reviewRepo.findByReviewStatus("PENDING");
    }

    @PostMapping("/enrichment/reviews/{id}/approve")
    public EnrichmentReviewItem approveReview(@PathVariable Long id, @RequestBody ReviewDecisionRequest req) {
        return ingestionService.approveReviewItem(id, req.reviewerId(), req.confirmedValue(), req.metricCode(), req.unit());
    }

    @GetMapping("/alerts/pending")
    public List<AlertEvent> pendingAlerts() {
        return alertRepo.findByStatusOrderByCreatedAtDesc("PENDING");
    }
}
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `mvn -f core-service/pom.xml test -Dtest=MetricIngestionServiceTest`
Expected: PASS

```bash
git add core-service/src/main/java/com/yfx/clinical/ingestion/ core-service/src/main/java/com/yfx/clinical/metric/ core-service/src/test/java/com/yfx/clinical/metric/
git commit -m "feat(core): add raw ingestion, enrichment review queue, sync alerting, and snapshots"
```

---

### Task 6: Intervention Draft Approval & Internal De-identified Auth Gateway

**Files (Global MVC Layered Structure + Alibaba Java Guidelines + Chinese Javadoc):**
- Create: `core-service/src/main/java/com/yfx/clinical/entity/InterventionDraft.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/InternalAccessAudit.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/InterventionDraftRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/InternalAccessAuditRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/service/InterventionService.java`, `InternalClinicalService.java` (interfaces)
- Create: `core-service/src/main/java/com/yfx/clinical/service/impl/InterventionServiceImpl.java`, `InternalClinicalServiceImpl.java`
- Create: `core-service/src/main/java/com/yfx/clinical/dto/InterventionReviewRequest.java`, `CreateDraftRequest.java`, `CommitEnrichmentRequest.java`, `FlagEnrichmentRequest.java`
- Create: `core-service/src/main/java/com/yfx/clinical/controller/InterventionController.java`
- Create: `core-service/src/main/java/com/yfx/clinical/controller/InternalClinicalController.java`
- Test: `core-service/src/test/java/com/yfx/clinical/controller/InternalClinicalControllerTest.java`

**Interfaces:**
- Produces: `/internal/v1/patients/{pseudoId}/summary`, `/internal/v1/interventions/drafts`, `/internal/v1/raw-events/pending`, `/internal/v1/enrichment/commit`, `/internal/v1/enrichment/flag`.

- [ ] **Step 1: Write failing `InternalClinicalControllerTest.java`**

```java
package com.yfx.clinical.internal;

import com.yfx.clinical.patient.PatientEnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InternalClinicalControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Test
    void rejectsMissingTokenAndPatientCrossAccessAndStripsPii() throws Exception {
        var p1 = enrollmentService.createPatient("P-INT-1", "机密姓名", "M", LocalDate.of(1975, 1, 1), "13800001111", "{}");
        var p2 = enrollmentService.createPatient("P-INT-2", "他人姓名", "F", LocalDate.of(1980, 1, 1), "13800002222", "{}");

        // 1. Missing token -> 401
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary"))
                .andExpect(status().isUnauthorized());

        // 2. Patient accessing another patient -> 403
        mockMvc.perform(get("/internal/v1/patients/" + p2.getPatientPseudoId() + "/summary")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .header("X-Actor-Role", "PATIENT")
                        .header("X-Actor-Id", String.valueOf(p1.getId())))
                .andExpect(status().isForbidden());

        // 3. Doctor accessing p1 -> 200 without PII fields
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .header("X-Actor-Role", "DOCTOR")
                        .header("X-Actor-Id", "DOC-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientPseudoId").value(p1.getPatientPseudoId()))
                .andExpect(jsonPath("$.name").doesNotExist())
                .andExpect(jsonPath("$.phoneMasked").doesNotExist());

        // 4. Patient cannot create intervention draft -> 403
        mockMvc.perform(post("/internal/v1/interventions/drafts")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .header("X-Actor-Role", "PATIENT")
                        .header("X-Actor-Id", String.valueOf(p1.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientPseudoId\":\"" + p1.getPatientPseudoId() + "\",\"diseaseCode\":\"T2DM\",\"draftType\":\"FOLLOWUP\",\"contentJson\":\"{}\"}"))
                .andExpect(status().isForbidden());
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -f core-service/pom.xml test -Dtest=InternalClinicalControllerTest`
Expected: FAIL (`404 Not Found`).

- [ ] **Step 3: Implement `InterventionDraft`, `InternalAccessAudit`, and `InternalClinicalController`**

```java
// InterventionDraft.java
package com.yfx.clinical.intervention;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "intervention_draft", schema = "clinical")
public class InterventionDraft {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;
    @Column(name = "source_run_id")
    private String sourceRunId;
    @Column(name = "draft_type", nullable = false)
    private String draftType;
    @Column(name = "content_json", nullable = false)
    private String contentJson;
    @Column(name = "citations_json", nullable = false)
    private String citationsJson = "[]";
    @Column(nullable = false)
    private String status = "DRAFT";
    @Column(name = "reviewed_by")
    private String reviewedBy;
    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public Long getDiseaseId() { return diseaseId; }
    public void setDiseaseId(Long diseaseId) { this.diseaseId = diseaseId; }
    public String getSourceRunId() { return sourceRunId; }
    public void setSourceRunId(String sourceRunId) { this.sourceRunId = sourceRunId; }
    public String getDraftType() { return draftType; }
    public void setDraftType(String draftType) { this.draftType = draftType; }
    public String getContentJson() { return contentJson; }
    public void setContentJson(String contentJson) { this.contentJson = contentJson; }
    public String getCitationsJson() { return citationsJson; }
    public void setCitationsJson(String citationsJson) { this.citationsJson = citationsJson; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
}

// InterventionDraftRepository.java
package com.yfx.clinical.intervention;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface InterventionDraftRepository extends JpaRepository<InterventionDraft, Long> {
    List<InterventionDraft> findByPatientIdAndStatus(Long patientId, String status);
    List<InterventionDraft> findByPatientId(Long patientId);
}

// InterventionController.java
package com.yfx.clinical.intervention;

import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/clinical/v1/interventions")
public class InterventionController {
    private final InterventionDraftRepository draftRepo;

    public record ReviewReq(String doctorId, String contentJson, boolean approved) {}

    public InterventionController(InterventionDraftRepository draftRepo) {
        this.draftRepo = draftRepo;
    }

    @GetMapping("/patient/{patientId}")
    public List<InterventionDraft> listByPatient(@PathVariable Long patientId,
                                                 @RequestParam(required = false) String status) {
        return status == null ? draftRepo.findByPatientId(patientId)
                : draftRepo.findByPatientIdAndStatus(patientId, status);
    }

    @PostMapping("/{draftId}/review")
    public InterventionDraft reviewDraft(@PathVariable Long draftId, @RequestBody ReviewReq req) {
        InterventionDraft draft = draftRepo.findById(draftId)
                .orElseThrow(() -> new IllegalArgumentException("Draft not found: " + draftId));
        if (req.contentJson() != null) draft.setContentJson(req.contentJson());
        draft.setStatus(req.approved() ? "APPROVED" : "REJECTED");
        draft.setReviewedBy(req.doctorId());
        draft.setReviewedAt(LocalDateTime.now());
        return draftRepo.save(draft);
    }
}
```

```java
// InternalAccessAudit.java
package com.yfx.clinical.internal;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "internal_access_audit", schema = "clinical")
public class InternalAccessAudit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "actor_role", nullable = false)
    private String actorRole;
    @Column(name = "actor_id", nullable = false)
    private String actorId;
    @Column(nullable = false)
    private String endpoint;
    @Column(name = "target_patient_id")
    private Long targetPatientId;
    @Column(name = "accessed_at", nullable = false)
    private LocalDateTime accessedAt = LocalDateTime.now();

    public void setActorRole(String actorRole) { this.actorRole = actorRole; }
    public void setActorId(String actorId) { this.actorId = actorId; }
    public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
    public void setTargetPatientId(Long targetPatientId) { this.targetPatientId = targetPatientId; }
}

// InternalAccessAuditRepository.java
package com.yfx.clinical.internal;
import org.springframework.data.jpa.repository.JpaRepository;
public interface InternalAccessAuditRepository extends JpaRepository<InternalAccessAudit, Long> {}
```

`InternalClinicalController.java`:
```java
package com.yfx.clinical.internal;

import com.yfx.clinical.disease.DiseaseTemplateRepository;
import com.yfx.clinical.ingestion.EnrichmentReviewItem;
import com.yfx.clinical.ingestion.RawClinicalEvent;
import com.yfx.clinical.ingestion.RawClinicalEventRepository;
import com.yfx.clinical.intervention.InterventionDraft;
import com.yfx.clinical.intervention.InterventionDraftRepository;
import com.yfx.clinical.metric.*;
import com.yfx.clinical.patient.PatientProfile;
import com.yfx.clinical.patient.PatientProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/internal/v1")
public class InternalClinicalController {
    private final String expectedToken;
    private final PatientProfileRepository profileRepo;
    private final DiseaseTemplateRepository diseaseRepo;
    private final MetricRecordRepository metricRepo;
    private final DiseaseFeatureSnapshotRepository snapshotRepo;
    private final AlertEventRepository alertRepo;
    private final InterventionDraftRepository draftRepo;
    private final RawClinicalEventRepository rawRepo;
    private final MetricIngestionService ingestionService;
    private final InternalAccessAuditRepository auditRepo;

    public record CreateDraftReq(String patientPseudoId, String diseaseCode, String sourceRunId,
                                 String draftType, String contentJson, String citationsJson) {}
    public record CommitEnrichmentReq(Long rawEventId, Long patientId, String diseaseCode, String sourceSystem,
                                      String externalCode, String sourceUnit, double value,
                                      LocalDateTime measuredAt, String contextTagsJson) {}
    public record FlagEnrichmentReq(Long rawEventId, Long patientId, String diseaseCode, String proposedPayloadJson,
                                    String inferredTagsJson, double confidence, String evidenceExcerpt) {}

    public InternalClinicalController(
            @Value("${yfx.internal.service-token}") String expectedToken,
            PatientProfileRepository profileRepo,
            DiseaseTemplateRepository diseaseRepo,
            MetricRecordRepository metricRepo,
            DiseaseFeatureSnapshotRepository snapshotRepo,
            AlertEventRepository alertRepo,
            InterventionDraftRepository draftRepo,
            RawClinicalEventRepository rawRepo,
            MetricIngestionService ingestionService,
            InternalAccessAuditRepository auditRepo) {
        this.expectedToken = expectedToken;
        this.profileRepo = profileRepo;
        this.diseaseRepo = diseaseRepo;
        this.metricRepo = metricRepo;
        this.snapshotRepo = snapshotRepo;
        this.alertRepo = alertRepo;
        this.draftRepo = draftRepo;
        this.rawRepo = rawRepo;
        this.ingestionService = ingestionService;
        this.auditRepo = auditRepo;
    }

    private void verifyAuth(String token, String role, String actorId, String endpoint, Long targetPatientId) {
        if (token == null || !token.equals(expectedToken)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service token");
        }
        if (role == null || actorId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing actor context");
        }
        if ("PATIENT".equals(role) && targetPatientId != null && !String.valueOf(targetPatientId).equals(actorId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-patient access denied");
        }
        InternalAccessAudit audit = new InternalAccessAudit();
        audit.setActorRole(role);
        audit.setActorId(actorId);
        audit.setEndpoint(endpoint);
        audit.setTargetPatientId(targetPatientId);
        auditRepo.save(audit);
    }

    @GetMapping("/patients/{pseudoId}/summary")
    public Map<String, Object> getDeidentifiedSummary(
            @PathVariable String pseudoId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestHeader(value = "X-Actor-Role", required = false) String role,
            @RequestHeader(value = "X-Actor-Id", required = false) String actorId) {
        PatientProfile p = profileRepo.findByPatientPseudoId(pseudoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        verifyAuth(token, role, actorId, "/internal/v1/patients/" + pseudoId + "/summary", p.getId());
        if ("RESEARCHER".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Researcher cannot read clinical summary");
        }
        int age = Period.between(p.getBirthDate(), LocalDate.now()).getYears();
        return Map.of(
                "patientPseudoId", p.getPatientPseudoId(),
                "gender", p.getGender(),
                "ageGroup", (age / 10 * 10) + "-" + (age / 10 * 10 + 9),
                "baselineJson", p.getBaselineJson(),
                "snapshots", snapshotRepo.findByPatientId(p.getId()),
                "recentMetrics", metricRepo.findByPatientIdOrderByMeasuredAtDesc(p.getId()).stream().limit(20).toList(),
                "pendingAlerts", alertRepo.findByPatientIdAndStatus(p.getId(), "PENDING")
        );
    }

    @PostMapping("/interventions/drafts")
    public InterventionDraft createDraft(
            @RequestBody CreateDraftReq req,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestHeader(value = "X-Actor-Role", required = false) String role,
            @RequestHeader(value = "X-Actor-Id", required = false) String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/interventions/drafts", null);
        if (!"DOCTOR".equals(role) && !"SYSTEM".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only DOCTOR or SYSTEM can create drafts");
        }
        PatientProfile p = profileRepo.findByPatientPseudoId(req.patientPseudoId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var disease = diseaseRepo.findByCode(req.diseaseCode())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        InterventionDraft draft = new InterventionDraft();
        draft.setPatientId(p.getId());
        draft.setDiseaseId(disease.getId());
        draft.setSourceRunId(req.sourceRunId());
        draft.setDraftType(req.draftType());
        draft.setContentJson(req.contentJson());
        draft.setCitationsJson(req.citationsJson() == null ? "[]" : req.citationsJson());
        draft.setStatus("DRAFT");
        return draftRepo.save(draft);
    }

    @GetMapping("/raw-events/pending")
    public List<RawClinicalEvent> listPendingRawEvents(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestHeader(value = "X-Actor-Role", required = false) String role,
            @RequestHeader(value = "X-Actor-Id", required = false) String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/raw-events/pending", null);
        return rawRepo.findByProcessStatus("RECEIVED");
    }

    @PostMapping("/enrichment/commit")
    public MetricRecord commitEnrichment(
            @RequestBody CommitEnrichmentReq req,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestHeader(value = "X-Actor-Role", required = false) String role,
            @RequestHeader(value = "X-Actor-Id", required = false) String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/enrichment/commit", req.patientId());
        return ingestionService.commitEnrichedMetric(
                req.patientId(), req.diseaseCode(), req.rawEventId(), req.sourceSystem(),
                req.externalCode(), req.sourceUnit(), req.value(),
                req.measuredAt() == null ? LocalDateTime.now() : req.measuredAt(),
                "ENRICHMENT", "AGENT", req.contextTagsJson());
    }

    @PostMapping("/enrichment/flag")
    public EnrichmentReviewItem flagEnrichment(
            @RequestBody FlagEnrichmentReq req,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestHeader(value = "X-Actor-Role", required = false) String role,
            @RequestHeader(value = "X-Actor-Id", required = false) String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/enrichment/flag", req.patientId());
        return ingestionService.flagForReview(
                req.rawEventId(), req.patientId(), req.diseaseCode(),
                req.proposedPayloadJson(), req.inferredTagsJson(), req.confidence(), req.evidenceExcerpt());
    }
}
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `mvn -f core-service/pom.xml test -Dtest=InternalClinicalControllerTest`
Expected: PASS

```bash
git add core-service/src/main/java/com/yfx/clinical/intervention/ core-service/src/main/java/com/yfx/clinical/internal/ core-service/src/test/java/com/yfx/clinical/internal/
git commit -m "feat(core): add intervention draft review and de-identified internal API"
```

---

### Task 7: Clinical Research Core (Projects, Cohort Screening, CRF Alignment & De-identified Export)

**Files (Global MVC Layered Structure + Alibaba Java Guidelines + Chinese Javadoc):**
- Create: `core-service/src/main/java/com/yfx/clinical/entity/ResearchProject.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/ResearchSubject.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/ResearchCrfRecord.java`
- Create: `core-service/src/main/java/com/yfx/clinical/entity/ResearchAuditLog.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/ResearchProjectRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/ResearchSubjectRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/ResearchCrfRecordRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/repository/ResearchAuditLogRepository.java`
- Create: `core-service/src/main/java/com/yfx/clinical/service/ResearchService.java` (interface)
- Create: `core-service/src/main/java/com/yfx/clinical/service/impl/ResearchServiceImpl.java`
- Create: `core-service/src/main/java/com/yfx/clinical/dto/CreateResearchProjectRequest.java`
- Create: `core-service/src/main/java/com/yfx/clinical/controller/ResearchController.java`
- Test: `core-service/src/test/java/com/yfx/clinical/service/ResearchServiceTest.java`

**Interfaces:**
- Consumes: `PatientProfileRepository`, `PatientEnrollmentRepository`, `MetricRecordRepository`, `DiseaseTemplateRepository`.
- Produces: `ResearchService.createProject(...)`, `screenCohort(...)`, `alignBaselineCrf(...)`, `exportDeidentifiedMatrix(...)`, `ResearchController` (`/api/clinical/v1/research`).

- [ ] **Step 1: Write failing `ResearchServiceTest.java`**

```java
package com.yfx.clinical.research;

import com.yfx.clinical.metric.MetricIngestionService;
import com.yfx.clinical.patient.PatientEnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ResearchServiceTest {

    @Autowired
    private ResearchService researchService;
    @Autowired
    private PatientEnrollmentService enrollmentService;
    @Autowired
    private MetricIngestionService ingestionService;
    @Autowired
    private ResearchAuditLogRepository auditRepo;

    @Test
    void requiresIrbAndScreensCohortAndExportsWithoutPii() {
        assertThatThrownBy(() -> researchService.createProject(
                "No IRB Study", "T2DM", "DOC-1", "   ", "COHORT", "{}"))
                .isInstanceOf(IllegalArgumentException.class);

        var p1 = enrollmentService.createPatient("P-RES-1", "绝密患者甲", "M", LocalDate.of(1970, 4, 1), "13500001111", "{}");
        enrollmentService.enrollDirect(p1.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(p1.getId(), "T2DM", null, "CLINICAL_UI", "hba1c", "%", 8.6,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        var p2 = enrollmentService.createPatient("P-RES-2", "绝密患者乙", "F", LocalDate.of(2005, 4, 1), "13500002222", "{}");
        enrollmentService.enrollDirect(p2.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(p2.getId(), "T2DM", null, "CLINICAL_UI", "hba1c", "%", 6.2,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        var project = researchService.createProject(
                "T2DM强化管理队列", "T2DM", "DOC-1", "IRB-2026-088", "COHORT",
                "{\"minAge\":40,\"maxAge\":75,\"metricCode\":\"hba1c\",\"minMetricValue\":7.5}");

        var subjects = researchService.screenCohort(project.getId(), "DOC-1");
        assertThat(subjects).hasSize(1);
        assertThat(subjects.get(0).getSubjectCode()).isEqualTo("SUBJ-0001");

        researchService.alignBaselineCrf(project.getId(), "DOC-1");
        var exported = researchService.exportDeidentifiedMatrix(project.getId(), "DOC-1");
        assertThat(exported).hasSize(1);
        var row = exported.get(0);
        assertThat(row.get("subjectCode")).isEqualTo("SUBJ-0001");
        assertThat(row).doesNotContainKeys("name", "patientNo", "phoneMasked", "birthDate");
        assertThat(auditRepo.findByProjectId(project.getId())).hasSizeGreaterThanOrEqualTo(3);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -f core-service/pom.xml test -Dtest=ResearchServiceTest`
Expected: FAIL (`ResearchService cannot be resolved`).

- [ ] **Step 3: Implement research entities, repositories, `ResearchService`, and `ResearchController`**

```java
// ResearchProject.java
package com.yfx.clinical.research;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "research_project", schema = "clinical")
public class ResearchProject {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String title;
    @Column(name = "disease_code", nullable = false)
    private String diseaseCode;
    @Column(name = "pi_doctor_id", nullable = false)
    private String piDoctorId;
    @Column(name = "irb_approval_no", nullable = false)
    private String irbApprovalNo;
    @Column(name = "study_type", nullable = false)
    private String studyType;
    @Column(name = "criteria_json", nullable = false)
    private String criteriaJson = "{}";
    @Column(nullable = false)
    private String status = "ACTIVE";
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDiseaseCode() { return diseaseCode; }
    public void setDiseaseCode(String diseaseCode) { this.diseaseCode = diseaseCode; }
    public String getPiDoctorId() { return piDoctorId; }
    public void setPiDoctorId(String piDoctorId) { this.piDoctorId = piDoctorId; }
    public String getIrbApprovalNo() { return irbApprovalNo; }
    public void setIrbApprovalNo(String irbApprovalNo) { this.irbApprovalNo = irbApprovalNo; }
    public String getStudyType() { return studyType; }
    public void setStudyType(String studyType) { this.studyType = studyType; }
    public String getCriteriaJson() { return criteriaJson; }
    public void setCriteriaJson(String criteriaJson) { this.criteriaJson = criteriaJson; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

// ResearchSubject.java
package com.yfx.clinical.research;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "research_subject", schema = "clinical")
public class ResearchSubject {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "project_id", nullable = false)
    private Long projectId;
    @Column(name = "subject_code", nullable = false)
    private String subjectCode;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "group_arm", nullable = false)
    private String groupArm = "UNASSIGNED";
    @Column(name = "inclusion_status", nullable = false)
    private String inclusionStatus = "INCLUDED";
    @Column(name = "enrolled_at", nullable = false)
    private LocalDateTime enrolledAt = LocalDateTime.now();

    public Long getId() { return id; }
    public Long getProjectId() { return projectId; }
    public void setProjectId(Long projectId) { this.projectId = projectId; }
    public String getSubjectCode() { return subjectCode; }
    public void setSubjectCode(String subjectCode) { this.subjectCode = subjectCode; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public String getGroupArm() { return groupArm; }
    public void setGroupArm(String groupArm) { this.groupArm = groupArm; }
    public String getInclusionStatus() { return inclusionStatus; }
    public void setInclusionStatus(String inclusionStatus) { this.inclusionStatus = inclusionStatus; }
}

// ResearchCrfRecord.java
package com.yfx.clinical.research;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "research_crf_record", schema = "clinical")
public class ResearchCrfRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "project_id", nullable = false)
    private Long projectId;
    @Column(name = "subject_id", nullable = false)
    private Long subjectId;
    @Column(name = "visit_code", nullable = false)
    private String visitCode;
    @Column(name = "values_json", nullable = false)
    private String valuesJson;
    @Column(name = "provenance_json", nullable = false)
    private String provenanceJson = "{}";
    @Column(name = "qc_status", nullable = false)
    private String qcStatus = "AUTO_FILLED";
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public Long getProjectId() { return projectId; }
    public void setProjectId(Long projectId) { this.projectId = projectId; }
    public Long getSubjectId() { return subjectId; }
    public void setSubjectId(Long subjectId) { this.subjectId = subjectId; }
    public String getVisitCode() { return visitCode; }
    public void setVisitCode(String visitCode) { this.visitCode = visitCode; }
    public String getValuesJson() { return valuesJson; }
    public void setValuesJson(String valuesJson) { this.valuesJson = valuesJson; }
    public String getProvenanceJson() { return provenanceJson; }
    public void setProvenanceJson(String provenanceJson) { this.provenanceJson = provenanceJson; }
    public String getQcStatus() { return qcStatus; }
    public void setQcStatus(String qcStatus) { this.qcStatus = qcStatus; }
}

// ResearchAuditLog.java
package com.yfx.clinical.research;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "research_audit_log", schema = "clinical")
public class ResearchAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "project_id", nullable = false)
    private Long projectId;
    @Column(name = "actor_id", nullable = false)
    private String actorId;
    @Column(nullable = false)
    private String action;
    @Column(name = "params_json", nullable = false)
    private String paramsJson = "{}";
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public void setProjectId(Long projectId) { this.projectId = projectId; }
    public void setActorId(String actorId) { this.actorId = actorId; }
    public void setAction(String action) { this.action = action; }
    public void setParamsJson(String paramsJson) { this.paramsJson = paramsJson; }
}
```

Repositories:
```java
// ResearchProjectRepository.java
package com.yfx.clinical.research;
import org.springframework.data.jpa.repository.JpaRepository;
public interface ResearchProjectRepository extends JpaRepository<ResearchProject, Long> {}

// ResearchSubjectRepository.java
package com.yfx.clinical.research;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface ResearchSubjectRepository extends JpaRepository<ResearchSubject, Long> {
    List<ResearchSubject> findByProjectId(Long projectId);
    Optional<ResearchSubject> findByProjectIdAndPatientId(Long projectId, Long patientId);
}

// ResearchCrfRecordRepository.java
package com.yfx.clinical.research;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface ResearchCrfRecordRepository extends JpaRepository<ResearchCrfRecord, Long> {
    List<ResearchCrfRecord> findByProjectId(Long projectId);
    Optional<ResearchCrfRecord> findByProjectIdAndSubjectIdAndVisitCode(Long projectId, Long subjectId, String visitCode);
}

// ResearchAuditLogRepository.java
package com.yfx.clinical.research;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ResearchAuditLogRepository extends JpaRepository<ResearchAuditLog, Long> {
    List<ResearchAuditLog> findByProjectId(Long projectId);
}
```

`ResearchService.java`:
```java
package com.yfx.clinical.research;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.disease.DiseaseTemplateRepository;
import com.yfx.clinical.metric.MetricRecord;
import com.yfx.clinical.metric.MetricRecordRepository;
import com.yfx.clinical.patient.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.util.*;

@Service
public class ResearchService {
    private final ResearchProjectRepository projectRepo;
    private final ResearchSubjectRepository subjectRepo;
    private final ResearchCrfRecordRepository crfRepo;
    private final ResearchAuditLogRepository auditRepo;
    private final DiseaseTemplateRepository diseaseRepo;
    private final PatientProfileRepository profileRepo;
    private final PatientEnrollmentRepository enrollmentRepo;
    private final MetricRecordRepository metricRepo;
    private final ObjectMapper objectMapper;

    public ResearchService(
            ResearchProjectRepository projectRepo,
            ResearchSubjectRepository subjectRepo,
            ResearchCrfRecordRepository crfRepo,
            ResearchAuditLogRepository auditRepo,
            DiseaseTemplateRepository diseaseRepo,
            PatientProfileRepository profileRepo,
            PatientEnrollmentRepository enrollmentRepo,
            MetricRecordRepository metricRepo,
            ObjectMapper objectMapper) {
        this.projectRepo = projectRepo;
        this.subjectRepo = subjectRepo;
        this.crfRepo = crfRepo;
        this.auditRepo = auditRepo;
        this.diseaseRepo = diseaseRepo;
        this.profileRepo = profileRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.metricRepo = metricRepo;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ResearchProject createProject(String title, String diseaseCode, String piDoctorId,
                                         String irbApprovalNo, String studyType, String criteriaJson) {
        if (irbApprovalNo == null || irbApprovalNo.isBlank()) {
            throw new IllegalArgumentException("IRB approval number is required for research projects");
        }
        diseaseRepo.findByCode(diseaseCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease: " + diseaseCode));
        ResearchProject p = new ResearchProject();
        p.setTitle(title);
        p.setDiseaseCode(diseaseCode);
        p.setPiDoctorId(piDoctorId);
        p.setIrbApprovalNo(irbApprovalNo.trim());
        p.setStudyType(studyType);
        p.setCriteriaJson(criteriaJson == null ? "{}" : criteriaJson);
        return projectRepo.save(p);
    }

    @Transactional
    public List<ResearchSubject> screenCohort(Long projectId, String actorId) {
        ResearchProject project = projectRepo.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project not found: " + projectId));
        var disease = diseaseRepo.findByCode(project.getDiseaseCode()).orElseThrow();
        JsonNode criteria;
        try {
            criteria = objectMapper.readTree(project.getCriteriaJson());
        } catch (Exception e) {
            criteria = objectMapper.createObjectNode();
        }
        int minAge = criteria.path("minAge").asInt(0);
        int maxAge = criteria.path("maxAge").asInt(120);
        String metricCode = criteria.path("metricCode").asText("");
        double minMetric = criteria.path("minMetricValue").asDouble(Double.NEGATIVE_INFINITY);

        int seq = subjectRepo.findByProjectId(projectId).size() + 1;
        List<ResearchSubject> result = new ArrayList<>();
        for (PatientProfile p : profileRepo.findAll()) {
            var enrollment = enrollmentRepo.findByPatientIdAndDiseaseId(p.getId(), disease.getId());
            if (enrollment.isEmpty() || !"ACTIVE".equals(enrollment.get().getScreeningStatus())) continue;
            int age = Period.between(p.getBirthDate(), LocalDate.now()).getYears();
            if (age < minAge || age > maxAge) continue;
            if (!metricCode.isBlank()) {
                boolean hasMatch = metricRepo.findByPatientIdOrderByMeasuredAtDesc(p.getId()).stream()
                        .anyMatch(m -> metricCode.equals(m.getMetricCode()) && m.getValueNum() >= minMetric);
                if (!hasMatch) continue;
            }
            if (subjectRepo.findByProjectIdAndPatientId(projectId, p.getId()).isEmpty()) {
                ResearchSubject subj = new ResearchSubject();
                subj.setProjectId(projectId);
                subj.setPatientId(p.getId());
                subj.setSubjectCode(String.format("SUBJ-%04d", seq++));
                result.add(subjectRepo.save(subj));
            }
        }
        recordAudit(projectId, actorId, "SCREEN", project.getCriteriaJson());
        return result;
    }

    @Transactional
    public List<ResearchCrfRecord> alignBaselineCrf(Long projectId, String actorId) {
        List<ResearchSubject> subjects = subjectRepo.findByProjectId(projectId);
        List<ResearchCrfRecord> records = new ArrayList<>();
        for (ResearchSubject subj : subjects) {
            PatientProfile p = profileRepo.findById(subj.getPatientId()).orElseThrow();
            int age = Period.between(p.getBirthDate(), LocalDate.now()).getYears();
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("ageGroup", (age / 10 * 10) + "-" + (age / 10 * 10 + 9));
            values.put("gender", p.getGender());
            List<MetricRecord> metrics = metricRepo.findByPatientIdOrderByMeasuredAtDesc(p.getId());
            metrics.forEach(m -> values.putIfAbsent(m.getMetricCode(), m.getValueNum()));

            ResearchCrfRecord crf = crfRepo
                    .findByProjectIdAndSubjectIdAndVisitCode(projectId, subj.getId(), "BASELINE")
                    .orElseGet(ResearchCrfRecord::new);
            crf.setProjectId(projectId);
            crf.setSubjectId(subj.getId());
            crf.setVisitCode("BASELINE");
            try {
                crf.setValuesJson(objectMapper.writeValueAsString(values));
            } catch (Exception e) {
                crf.setValuesJson("{}");
            }
            crf.setQcStatus("AUTO_FILLED");
            records.add(crfRepo.save(crf));
        }
        recordAudit(projectId, actorId, "BUILD_CRF", "{\"visit\":\"BASELINE\"}");
        return records;
    }

    @Transactional
    public List<Map<String, Object>> exportDeidentifiedMatrix(Long projectId, String actorId) {
        Map<Long, String> subjectCodes = new HashMap<>();
        subjectRepo.findByProjectId(projectId).forEach(s -> subjectCodes.put(s.getId(), s.getSubjectCode()));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (ResearchCrfRecord r : crfRepo.findByProjectId(projectId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("subjectCode", subjectCodes.get(r.getSubjectId()));
            row.put("visitCode", r.getVisitCode());
            row.put("qcStatus", r.getQcStatus());
            try {
                JsonNode vals = objectMapper.readTree(r.getValuesJson());
                vals.fields().forEachRemaining(e -> row.put(e.getKey(), e.getValue().asText()));
            } catch (Exception ignored) {}
            rows.add(row);
        }
        recordAudit(projectId, actorId, "EXPORT", "{\"count\":" + rows.size() + "}");
        return rows;
    }

    private void recordAudit(Long projectId, String actorId, String action, String paramsJson) {
        ResearchAuditLog log = new ResearchAuditLog();
        log.setProjectId(projectId);
        log.setActorId(actorId);
        log.setAction(action);
        log.setParamsJson(paramsJson == null ? "{}" : paramsJson);
        auditRepo.save(log);
    }
}
```

`ResearchController.java`:
```java
package com.yfx.clinical.research;

import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/clinical/v1/research")
public class ResearchController {
    private final ResearchService researchService;
    private final ResearchProjectRepository projectRepo;

    public record CreateProjectReq(String title, String diseaseCode, String piDoctorId,
                                   String irbApprovalNo, String studyType, String criteriaJson) {}

    public ResearchController(ResearchService researchService, ResearchProjectRepository projectRepo) {
        this.researchService = researchService;
        this.projectRepo = projectRepo;
    }

    @GetMapping("/projects")
    public List<ResearchProject> listProjects() { return projectRepo.findAll(); }

    @PostMapping("/projects")
    public ResearchProject createProject(@RequestBody CreateProjectReq req) {
        return researchService.createProject(req.title(), req.diseaseCode(), req.piDoctorId(),
                req.irbApprovalNo(), req.studyType(), req.criteriaJson());
    }

    @PostMapping("/projects/{id}/screen")
    public List<ResearchSubject> screen(@PathVariable Long id, @RequestParam String actorId) {
        return researchService.screenCohort(id, actorId);
    }

    @PostMapping("/projects/{id}/crf/align-baseline")
    public List<ResearchCrfRecord> alignCrf(@PathVariable Long id, @RequestParam String actorId) {
        return researchService.alignBaselineCrf(id, actorId);
    }

    @GetMapping("/projects/{id}/export")
    public List<Map<String, Object>> export(@PathVariable Long id, @RequestParam String actorId) {
        return researchService.exportDeidentifiedMatrix(id, actorId);
    }
}
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `mvn -f core-service/pom.xml test -Dtest=ResearchServiceTest`
Expected: PASS

```bash
git add core-service/src/main/java/com/yfx/clinical/research/ core-service/src/test/java/com/yfx/clinical/research/
git commit -m "feat(core): add research projects, cohort screening, CRF alignment, and de-identified export"
```

---

### Task 8: Synthetic Metabolic Disease Seed Generator (`infra/seed`) & Full M1 Suite Verification

**Files:**
- Create: `infra/seed/generate_seed.py`
- Create: `infra/seed/test_generate_seed.py`

**Interfaces:**
- Consumes: `core-service` REST endpoints (`/api/clinical/v1/patients`, `/api/clinical/v1/metrics/direct`, `/api/clinical/v1/ingestion/events`).
- Produces: Deterministic 90-day synthetic `T2DM` & `HTN` dataset JSON + HTTP loader CLI.

- [ ] **Step 1: Write failing `infra/seed/test_generate_seed.py`**

```python
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from generate_seed import build_synthetic_dataset


def test_generates_t2dm_and_htn_patients_with_90_days_series():
    dataset = build_synthetic_dataset(seed=42, patient_count=6)
    assert len(dataset["patients"]) == 6
    diseases = {p["diseaseCode"] for p in dataset["patients"]}
    assert diseases == {"T2DM", "HTN"}
    assert len(dataset["rawEvents"]) >= 6
    assert all(len(p["metrics"]) >= 30 for p in dataset["patients"])
```

- [ ] **Step 2: Run test to verify it fails**

Run: `pytest infra/seed/test_generate_seed.py -v`
Expected: FAIL (`ModuleNotFoundError: No module named 'generate_seed'`).

- [ ] **Step 3: Write `infra/seed/generate_seed.py`**

```python
import argparse
import json
import random
from datetime import datetime, timedelta
from urllib import request


def build_synthetic_dataset(seed: int = 42, patient_count: int = 10) -> dict:
    rng = random.Random(seed)
    now = datetime(2026, 11, 28, 8, 0, 0)
    patients = []
    raw_events = []

    for i in range(patient_count):
        disease = "T2DM" if i % 2 == 0 else "HTN"
        patient_no = f"P-SEED-{i + 1:03d}"
        metrics = []
        for day_offset in range(0, 90, 3):
            ts = (now - timedelta(days=90 - day_offset)).isoformat()
            if disease == "T2DM":
                fbg = round(rng.uniform(5.2, 11.4), 1)
                metrics.append({"metricCode": "fasting_glucose", "value": fbg, "unit": "mmol/L", "measuredAt": ts})
                if day_offset % 30 == 0:
                    metrics.append({"metricCode": "hba1c", "value": round(rng.uniform(6.4, 9.2), 1), "unit": "%", "measuredAt": ts})
            else:
                sbp = round(rng.uniform(118, 168), 0)
                dbp = round(rng.uniform(74, 102), 0)
                metrics.append({"metricCode": "sbp", "value": sbp, "unit": "mmHg", "measuredAt": ts})
                metrics.append({"metricCode": "dbp", "value": dbp, "unit": "mmHg", "measuredAt": ts})

        patients.append({
            "patientNo": patient_no,
            "name": f"仿真患者{i + 1}",
            "gender": "M" if i % 2 == 0 else "F",
            "birthDate": f"{1955 + (i % 25)}-06-15",
            "phoneMasked": f"138****{1000 + i}",
            "diseaseCode": disease,
            "metrics": metrics,
        })
        raw_events.append({
            "sourceSystem": "EMR",
            "externalEventId": f"SEED-EMR-{i + 1}",
            "patientRef": patient_no,
            "eventType": "EMR",
            "payloadJson": json.dumps({"icd10": "E11.9" if disease == "T2DM" else "I10"}),
            "rawText": f"门诊记录: 患者确诊{'2型糖尿病，自测血糖波动' if disease == 'T2DM' else '原发性高血压，偶有晨起头晕'}。",
        })

    return {"patients": patients, "rawEvents": raw_events}


def load_into_api(base_url: str, dataset: dict) -> None:
    def post(path: str, payload: dict) -> dict:
        req = request.Request(
            f"{base_url.rstrip('/')}{path}",
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        with request.urlopen(req, timeout=10) as resp:
            return json.loads(resp.read().decode("utf-8"))

    for p in dataset["patients"]:
        created = post("/api/clinical/v1/patients", {
            "patientNo": p["patientNo"],
            "name": p["name"],
            "gender": p["gender"],
            "birthDate": p["birthDate"],
            "phoneMasked": p["phoneMasked"],
            "baselineJson": "{}",
        })
        post(f"/api/clinical/v1/patients/{created['id']}/enroll", {
            "diseaseCode": p["diseaseCode"],
            "doctorId": "DOC-SEED",
            "customTargetsJson": "{}",
        })
        for m in p["metrics"]:
            post("/api/clinical/v1/metrics/direct", {
                "patientId": created["id"],
                "diseaseCode": p["diseaseCode"],
                **m,
            })
    for evt in dataset["rawEvents"]:
        post("/api/clinical/v1/ingestion/events", evt)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", default="http://localhost:8081")
    parser.add_argument("--count", type=int, default=10)
    args = parser.parse_args()
    data = build_synthetic_dataset(patient_count=args.count)
    load_into_api(args.base_url, data)
    print(f"Loaded {len(data['patients'])} synthetic patients.")
```

- [ ] **Step 4: Run seed test and full M1 Maven test suite**

Run:
```bash
python -m pytest infra/seed/test_generate_seed.py -v
mvn -f core-service/pom.xml test
```
Expected: All M1 unit/integration tests and seed tests PASS.

- [ ] **Step 5: Commit**

```bash
git add infra/seed/
git commit -m "feat(infra): add synthetic metabolic disease dataset generator"
```

---

## Roadmap for Remaining Subsystem Plans (M2–M5)
Following the subsystem decomposition rule, subsequent plans will be generated and executed cleanly on their own boundaries:
- **M2 Plan (`ai-service/knowledge` & `curation`)**: `knowledge` Alembic migrations (`pgvector` + `tsvector`), multi-source connectors (PubMed/PMC, RSS/Web watcher, ClinicalTrials/ChiCTR, local PDF/DOCX/MD + watch folder + URL importer), `authority_tier` hybrid retrieval, and Knowledge Curation Agent.
- **M3 Plan (`ai-service/runtime`, `enrichment`, `research`, `skills/`)**: Multica-style `agent_run` state machine & priority queues, Claude Code `stream-json` Worker sandbox, `clinical-mcp`/`knowledge-mcp`/`research-mcp` profile isolation, model protocol gateway, medical guardrails, and initial `SKILL.md` + Python statistical/metric scripts.
- **M4 Plan (`web-app`)**: Vue 3 + TypeScript Doctor Workbench (patient queue, enrichment review pool, 360 view, Copilot SSE drawer, knowledge curation desk, `/doctor/research/*`) and Patient Follow-up Portal (`/patient/*`).
- **M5 Plan (E2E & Multi-disease Expansion)**: Full-stack E2E verification, clinical/research Eval suite, private LLM gateway switch test, and zero-code 3rd disease (`CKD`) onboarding verification.

