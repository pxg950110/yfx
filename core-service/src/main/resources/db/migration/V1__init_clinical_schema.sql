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
