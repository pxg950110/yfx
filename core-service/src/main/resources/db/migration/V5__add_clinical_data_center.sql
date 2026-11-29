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
