"""专病临床文本非结构化数据强化抽取服务与 Core 桥接实现。"""

import json
from typing import Protocol

import anthropic
import httpx
from pydantic import BaseModel

from app.config import settings


class EnrichmentProposal(BaseModel):
    """临床指标抽取候选提议。"""

    metric_code: str
    value: float
    unit: str
    confidence: float
    tags: list[str] = []
    excerpt: str = ""


class EnrichmentExtractor(Protocol):
    """临床文本抽取器协议接口。"""

    def extract(self, raw_text: str, disease_code: str) -> EnrichmentProposal:
        """从非结构化文本中提取结构化指标。"""
        ...


class AnthropicEnrichmentExtractor:
    """使用官方 Anthropic SDK 对原始非结构化临床文本进行落库前专病抽取与消歧。"""

    def __init__(self, client: anthropic.Anthropic | None = None) -> None:
        self._client = client or anthropic.Anthropic()

    def extract(self, raw_text: str, disease_code: str) -> EnrichmentProposal:
        """调用 Anthropic API 抽取指标，遇到模型安全拒答时返回零置信度保护对象。"""
        resp = self._client.beta.messages.create(
            model=settings.anthropic_model_primary,
            max_tokens=4096,
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
            thinking={"type": "adaptive"},
            output_config={
                "effort": "medium",
                "format": {"type": "json_schema", "schema": EnrichmentProposal.model_json_schema()},
            },
            messages=[{
                "role": "user",
                "content": f"专病: {disease_code}\n原始文本: {raw_text}\n请抽取标准化指标、单位、置信度(0-1)与专病特征标签。",
            }],
        )
        if resp.stop_reason == "refusal":
            return EnrichmentProposal(
                metric_code="unknown",
                value=0.0,
                unit="",
                confidence=0.0,
                excerpt=raw_text[:200],
            )
        text = "".join(b.text for b in resp.content if getattr(b, "type", None) == "text" or hasattr(b, "text"))
        return EnrichmentProposal.model_validate_json(text)


class CoreServiceBridge:
    """与 Java Core 服务进行受保护通信的内部服务桥接器。"""

    def __init__(self, core_url: str | None = None, token: str | None = None) -> None:
        self._url = (core_url or settings.core_service_url).rstrip("/")
        self._token = token or settings.internal_service_token

    def _headers(self) -> dict[str, str]:
        return {
            "X-Internal-Service-Token": self._token,
            "X-Actor-Role": "SYSTEM",
            "X-Actor-Id": "AI-ENRICHER",
        }

    def commit_enrichment(self, payload: dict) -> dict:
        """向 Core 服务提交高置信度临床指标自动落库。"""
        with httpx.Client(timeout=15.0) as client:
            resp = client.post(f"{self._url}/internal/v1/enrichment/commit", headers=self._headers(), json=payload)
            resp.raise_for_status()
            return resp.json()

    def flag_for_review(self, payload: dict) -> dict:
        """向 Core 服务提交低置信度指标以供人工临床审核。"""
        with httpx.Client(timeout=15.0) as client:
            resp = client.post(f"{self._url}/internal/v1/enrichment/flag", headers=self._headers(), json=payload)
            resp.raise_for_status()
            return resp.json()

    def commit_clinical_bundle(self, payload: dict) -> dict:
        """向 Core 服务提交全维临床数据包原子落库。"""
        with httpx.Client(timeout=15.0) as client:
            resp = client.post(
                f"{self._url}/internal/v1/datacenter/commit-bundle",
                headers=self._headers(),
                json=payload,
            )
            resp.raise_for_status()
            return resp.json()

    def get_patient_summary(self, pseudo_id: str) -> dict | None:
        """从 Core 服务检索指定患者的脱敏摘要档案。"""
        with httpx.Client(timeout=10.0) as client:
            resp = client.get(
                f"{self._url}/internal/v1/patients/{pseudo_id}/summary",
                headers=self._headers(),
            )
            if resp.status_code == 404:
                return None
            resp.raise_for_status()
            return resp.json()


class ClinicalEnrichmentService:
    """临床数据富集领域服务，执行置信度门禁（0.85）分流机制。"""

    CONFIDENCE_THRESHOLD = 0.85

    def __init__(self, extractor: EnrichmentExtractor, bridge: CoreServiceBridge) -> None:
        self._extractor = extractor
        self._bridge = bridge

    def process_event(self, raw_event_id: int, patient_id: int, disease_code: str, raw_text: str) -> dict:
        """处理原始临床事件并执行置信度门禁分流。"""
        proposal = self._extractor.extract(raw_text, disease_code)
        if proposal.confidence >= self.CONFIDENCE_THRESHOLD:
            res = self._bridge.commit_enrichment({
                "rawEventId": raw_event_id,
                "patientId": patient_id,
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": proposal.metric_code,
                "sourceUnit": proposal.unit,
                "value": proposal.value,
                "contextTagsJson": json.dumps({"tags": proposal.tags}, ensure_ascii=False),
            })
            return {"route": "AUTO_COMMITTED", "confidence": proposal.confidence, "result": res}
        res = self._bridge.flag_for_review({
            "rawEventId": raw_event_id,
            "patientId": patient_id,
            "diseaseCode": disease_code,
            "proposedPayloadJson": proposal.model_dump_json(),
            "inferredTagsJson": json.dumps(proposal.tags, ensure_ascii=False),
            "confidence": proposal.confidence,
            "evidenceExcerpt": proposal.excerpt or raw_text[:200],
        })
        return {"route": "FLAGGED_FOR_REVIEW", "confidence": proposal.confidence, "result": res}
