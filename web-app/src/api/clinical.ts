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
};
