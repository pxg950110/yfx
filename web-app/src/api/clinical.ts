/**
 * 专病临床业务 API 客户端与类型定义。
 * 对应 M1 core-service `/api/clinical/v1/*` 接口。
 */

import { http } from "./http";

export interface DiseaseTemplateResponse {
  id: number;
  code: string;
  name: string;
  version: string;
  skillKey: string;
  screeningRulesJson: string;
  status: string;
}

export interface CreateDiseaseRequest {
  code: string;
  name: string;
  version?: string;
  skillKey: string;
  screeningRulesJson: string;
  status?: string;
}

export interface MetricDefinitionResponse {
  id: number;
  diseaseId: number;
  code: string;
  name: string;
  unit: string;
  normalMin: number | null;
  normalMax: number | null;
  warnLow: number | null;
  warnHigh: number | null;
  criticalLow: number | null;
  criticalHigh: number | null;
  trendRuleJson: string | null;
}

export interface DiseaseMetricsResponse {
  disease: DiseaseTemplateResponse;
  metrics: MetricDefinitionResponse[];
}

export interface PatientProfileResponse {
  id: number;
  patientNo: string;
  patientPseudoId: string;
  name: string;
  gender: string;
  birthDate: string;
  phoneMasked: string;
  baselineJson: string;
  createdAt: string;
}

export interface PatientEnrollmentResponse {
  id: number;
  patientId: number;
  diseaseId: number;
  doctorId: string | null;
  customTargetsJson: string | null;
  screeningStatus: string;
  screeningReason: string | null;
  enrolledAt: string | null;
}

export interface ConfirmEnrollmentRequest {
  customTargetsJson?: string;
}

export interface EnrichmentReviewItemResponse {
  id: number;
  rawEventId: number;
  patientId: number;
  diseaseCode: string;
  proposedPayloadJson: string;
  inferredTagsJson: string;
  confidence: number;
  evidenceExcerpt: string;
  reviewStatus: string;
  reviewedBy: string | null;
  reviewedAt: string | null;
  createdAt: string;
}

export interface ReviewDecisionRequest {
  reviewerId: string;
  confirmedValue: number;
  metricCode: string;
  unit: string;
}

export interface AlertEventResponse {
  id: number;
  patientId: number;
  diseaseId: number;
  metricRecordId: number;
  severity: string;
  ruleCode: string;
  message: string;
  status: string;
  handledBy: string | null;
  handledAt: string | null;
  createdAt: string;
}

export interface DirectMetricRequest {
  patientId: number;
  diseaseCode: string;
  metricCode: string;
  value: number;
  unit: string;
  measuredAt?: string;
}

export interface MetricRecordResponse {
  id: number;
  patientId: number;
  diseaseId: number | null;
  rawEventId: number | null;
  metricCode: string;
  valueNum: number;
  unit: string;
  contextTagsJson: string;
  measuredAt: string;
  source: string;
  processedBy: string;
  dedupKey: string;
  createdAt: string;
}

export interface InterventionDraftResponse {
  id: number;
  patientId: number;
  diseaseId: number;
  sourceRunId: string;
  draftType: string;
  contentJson: string;
  citationsJson: string;
  status: string;
  reviewedBy: string | null;
  reviewedAt: string | null;
  createdAt: string;
}

export interface InterventionReviewRequest {
  doctorId: string;
  contentJson?: string;
  approved: boolean;
}

export interface ResearchProjectResponse {
  id: number;
  title: string;
  diseaseCode: string;
  piDoctorId: string;
  irbApprovalNo: string;
  studyType: string;
  criteriaJson: string;
  status: string;
  createdAt: string;
}

export interface CreateResearchProjectRequest {
  title: string;
  diseaseCode: string;
  piDoctorId: string;
  irbApprovalNo: string;
  studyType: string;
  criteriaJson?: string;
}

export interface ResearchSubjectResponse {
  id: number;
  projectId: number;
  subjectCode: string;
  groupArm: string;
  inclusionStatus: string;
  enrolledAt: string;
}

export interface ResearchCrfRecordResponse {
  id: number;
  projectId: number;
  subjectId: number;
  visitCode: string;
  valuesJson: string;
  provenanceJson: string;
  qcStatus: string;
  updatedAt: string;
}

export interface DataCenterOverviewResponse {
  totalPatients: number;
  totalEncounters: number;
  totalDiagnoses: number;
  totalMedications: number;
  totalReports: number;
  totalDocuments: number;
  averageQualityScore: number;
  missingDomainCounts: Record<string, number>;
}

export interface PatientDataQualityResponse {
  patientId: number;
  patientPseudoId: string;
  score: number;
  baselineScore: number;
  encounterScore: number;
  diagnosisScore: number;
  medicationScore: number;
  reportScore: number;
  metricScore: number;
  missingDomains: string[];
  evaluatedAt: string;
}

export interface ClinicalEncounterResponse {
  id: number;
  patientId: number;
  encounterNo: string;
  encounterType: string;
  department: string;
  attendingDoctor: string;
  visitAt: string;
  dischargeAt: string | null;
  chiefComplaint: string | null;
  rawEventId: number | null;
}

export interface PatientDiagnosisResponse {
  id: number;
  patientId: number;
  encounterId: number | null;
  icd10Code: string;
  diseaseName: string;
  diagnosisType: string;
  diagnosedAt: string;
  sourceStatus: string;
  rawEventId: number | null;
}

export interface MedicationOrderResponse {
  id: number;
  patientId: number;
  encounterId: number | null;
  drugName: string;
  genericName: string;
  dosage: string;
  frequency: string;
  route: string;
  startDate: string;
  endDate: string | null;
  status: string;
  rawEventId: number | null;
}

export interface LabExamReportResponse {
  id: number;
  patientId: number;
  encounterId: number | null;
  reportType: string;
  reportName: string;
  summaryText: string | null;
  itemsJson: string;
  reportedAt: string;
  abnormalFlag: boolean;
  rawEventId: number | null;
}

export interface ClinicalDocumentResponse {
  id: number;
  patientId: number;
  encounterId: number | null;
  docType: string;
  title: string;
  contentText: string;
  structuredJson: string;
  authoredAt: string;
  rawEventId: number | null;
}

export interface PatientDossierResponse {
  patient: PatientProfileResponse;
  quality: PatientDataQualityResponse;
  encounters: ClinicalEncounterResponse[];
  diagnoses: PatientDiagnosisResponse[];
  medications: MedicationOrderResponse[];
  labExamReports: LabExamReportResponse[];
  clinicalDocuments: ClinicalDocumentResponse[];
  metrics: MetricRecordResponse[];
  interventionDrafts: InterventionDraftResponse[];
}

export interface DataSourceConnectorResponse {
  id: number;
  name: string;
  sourceType: string;
  endpointOrPath: string;
  configJson: string;
  cronExpr: string | null;
  watermarkColumn: string | null;
  watermarkValue: string | null;
  enabled: boolean;
  status: string;
  lastSyncAt: string | null;
  totalIngested: number;
  createdAt: string;
}

export interface CreateConnectorRequest {
  name: string;
  sourceType: "HIS_DB_VIEW" | "LIS_API" | "FHIR_R4" | string;
  endpointOrPath: string;
  configJson?: string;
  cronExpr?: string;
  watermarkColumn?: string;
  watermarkValue?: string;
  enabled?: boolean;
}

export interface DataIngestionBatchResponse {
  id: number;
  connectorId: number | null;
  batchNo: string;
  sourceFormat: string;
  totalRecords: number;
  autoCommitted: number;
  flaggedReview: number;
  failedRecords: number;
  qualityScore: number;
  status: string;
  errorMessage: string | null;
  createdAt: string;
  finishedAt: string | null;
}

export interface SyntheticFactoryRequest {
  patientCount: number;
  diseaseMix?: string;
  days?: number;
  includeUnstructuredNotes?: boolean;
}

export interface SyntheticFactoryResponse {
  patientsCreated: number;
  encountersCreated: number;
  diagnosesCreated: number;
  medicationsCreated: number;
  reportsCreated: number;
  documentsCreated: number;
  metricsCreated: number;
  batchNo: string;
  averageQualityScore: number;
}

export const clinicalApi = {
  listDiseases(): Promise<DiseaseTemplateResponse[]> {
    return http.get<DiseaseTemplateResponse[]>("/api/clinical/v1/diseases");
  },

  createDisease(payload: CreateDiseaseRequest): Promise<DiseaseTemplateResponse> {
    return http.post<DiseaseTemplateResponse>("/api/clinical/v1/diseases", payload);
  },

  getDiseaseMetrics(code: string): Promise<DiseaseMetricsResponse> {
    return http.get<DiseaseMetricsResponse>(
      `/api/clinical/v1/diseases/${encodeURIComponent(code)}/metrics`
    );
  },

  listPatients(): Promise<PatientProfileResponse[]> {
    return http.get<PatientProfileResponse[]>("/api/clinical/v1/patients");
  },

  listCandidates(): Promise<PatientEnrollmentResponse[]> {
    return http.get<PatientEnrollmentResponse[]>("/api/clinical/v1/patients/candidates");
  },

  confirmEnrollment(
    enrollmentId: number | string,
    payload?: ConfirmEnrollmentRequest
  ): Promise<PatientEnrollmentResponse> {
    return http.post<PatientEnrollmentResponse>(
      `/api/clinical/v1/patients/enrollments/${enrollmentId}/confirm`,
      payload
    );
  },

  listPendingReviews(): Promise<EnrichmentReviewItemResponse[]> {
    return http.get<EnrichmentReviewItemResponse[]>("/api/clinical/v1/enrichment/reviews");
  },

  approveReview(
    id: number | string,
    payload: ReviewDecisionRequest
  ): Promise<EnrichmentReviewItemResponse> {
    return http.post<EnrichmentReviewItemResponse>(
      `/api/clinical/v1/enrichment/reviews/${id}/approve`,
      payload
    );
  },

  listPendingAlerts(): Promise<AlertEventResponse[]> {
    return http.get<AlertEventResponse[]>("/api/clinical/v1/alerts/pending");
  },

  listPatientMetrics(patientId: number | string): Promise<MetricRecordResponse[]> {
    return http.get<MetricRecordResponse[]>(`/api/clinical/v1/metrics/patient/${patientId}`);
  },

  listPatientEnrollments(patientId: number | string): Promise<PatientEnrollmentResponse[]> {
    return http.get<PatientEnrollmentResponse[]>(`/api/clinical/v1/patients/${patientId}/enrollments`);
  },

  recordDirectMetric(payload: DirectMetricRequest): Promise<MetricRecordResponse> {
    return http.post<MetricRecordResponse>("/api/clinical/v1/metrics/direct", payload);
  },

  listInterventions(
    patientId: number | string,
    actorRole?: string,
    actorId?: string,
    status?: string
  ): Promise<InterventionDraftResponse[]> {
    const headers: Record<string, string> = {};
    if (actorRole) headers["X-Actor-Role"] = actorRole;
    if (actorId) headers["X-Actor-Id"] = actorId;

    const params: Record<string, any> = {};
    if (status) params.status = status;

    return http.get<InterventionDraftResponse[]>(
      `/api/clinical/v1/interventions/patient/${patientId}`,
      { headers, params }
    );
  },

  reviewIntervention(
    draftId: number | string,
    payload: InterventionReviewRequest
  ): Promise<InterventionDraftResponse> {
    return http.post<InterventionDraftResponse>(
      `/api/clinical/v1/interventions/${draftId}/review`,
      payload
    );
  },

  listResearchProjects(): Promise<ResearchProjectResponse[]> {
    return http.get<ResearchProjectResponse[]>("/api/clinical/v1/research/projects");
  },

  createResearchProject(payload: CreateResearchProjectRequest): Promise<ResearchProjectResponse> {
    return http.post<ResearchProjectResponse>("/api/clinical/v1/research/projects", payload);
  },

  screenCohort(
    projectId: number | string,
    actorId: string
  ): Promise<ResearchSubjectResponse[]> {
    return http.post<ResearchSubjectResponse[]>(
      `/api/clinical/v1/research/projects/${projectId}/screen`,
      undefined,
      { params: { actorId } }
    );
  },

  alignBaselineCrf(
    projectId: number | string,
    actorId: string
  ): Promise<ResearchCrfRecordResponse[]> {
    return http.post<ResearchCrfRecordResponse[]>(
      `/api/clinical/v1/research/projects/${projectId}/crf/align-baseline`,
      undefined,
      { params: { actorId } }
    );
  },

  exportResearchMatrix(
    projectId: number | string,
    actorId: string
  ): Promise<Record<string, any>[]> {
    return http.get<Record<string, any>[]>(
      `/api/clinical/v1/research/projects/${projectId}/export`,
      { params: { actorId } }
    );
  },

  getDataCenterOverview(): Promise<DataCenterOverviewResponse> {
    return http.get<DataCenterOverviewResponse>("/api/clinical/v1/datacenter/overview");
  },

  listDataQuality(): Promise<PatientDataQualityResponse[]> {
    return http.get<PatientDataQualityResponse[]>("/api/clinical/v1/datacenter/quality");
  },

  getPatientDossier(patientId: number | string): Promise<PatientDossierResponse> {
    return http.get<PatientDossierResponse>(`/api/clinical/v1/patients/${patientId}/dossier`);
  },

  listConnectors(): Promise<DataSourceConnectorResponse[]> {
    return http.get<DataSourceConnectorResponse[]>("/api/clinical/v1/datacenter/connectors");
  },

  createConnector(payload: CreateConnectorRequest): Promise<DataSourceConnectorResponse> {
    return http.post<DataSourceConnectorResponse>("/api/clinical/v1/datacenter/connectors", payload);
  },

  testConnector(id: number | string): Promise<Record<string, any>> {
    return http.post<Record<string, any>>(`/api/clinical/v1/datacenter/connectors/${id}/test`);
  },

  syncConnector(id: number | string): Promise<DataIngestionBatchResponse> {
    return http.post<DataIngestionBatchResponse>(`/api/clinical/v1/datacenter/connectors/${id}/sync`);
  },

  toggleConnector(id: number | string): Promise<DataSourceConnectorResponse> {
    return http.patch<DataSourceConnectorResponse>(`/api/clinical/v1/datacenter/connectors/${id}/toggle`);
  },

  listBatches(): Promise<DataIngestionBatchResponse[]> {
    return http.get<DataIngestionBatchResponse[]>("/api/clinical/v1/datacenter/batches");
  },

  generateSyntheticData(payload: SyntheticFactoryRequest): Promise<SyntheticFactoryResponse> {
    return http.post<SyntheticFactoryResponse>("/api/clinical/v1/datacenter/synthetic-factory", payload);
  },
};
