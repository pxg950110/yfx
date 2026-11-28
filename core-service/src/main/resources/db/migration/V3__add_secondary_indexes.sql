CREATE INDEX idx_metric_record_patient_disease_time ON clinical.metric_record(patient_id, disease_id, measured_at);
CREATE INDEX idx_metric_record_patient_time ON clinical.metric_record(patient_id, measured_at);
CREATE INDEX idx_alert_event_patient_disease_status ON clinical.alert_event(patient_id, disease_id, status);
CREATE INDEX idx_enrichment_review_status ON clinical.enrichment_review_queue(review_status);
CREATE INDEX idx_raw_event_process_status ON clinical.raw_clinical_event(process_status);
CREATE INDEX idx_intervention_draft_patient_status ON clinical.intervention_draft(patient_id, status);
CREATE INDEX idx_internal_audit_actor ON clinical.internal_access_audit(actor_id);
CREATE INDEX idx_research_audit_project ON clinical.research_audit_log(project_id);
