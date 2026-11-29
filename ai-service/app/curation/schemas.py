"""知识审查 Agent 数据契约与 PICO 摘要模型定义。"""

from typing import Literal
from pydantic import BaseModel, Field


class PicoSummary(BaseModel):
    """循证医学 PICO 结构化摘要模型。

    Attributes:
        population: 研究人群/患者群体 (P: Patient/Population)。
        intervention: 干预措施/试验药物/诊疗技术 (I: Intervention)。
        comparison: 对照组干预/标准治疗/安慰剂 (C: Comparison)。
        outcome: 核心临床结局指标及疗效终点 (O: Outcome)。
    """

    population: str = Field(default="", description="研究人群特征")
    intervention: str = Field(default="", description="主要干预手段")
    comparison: str = Field(default="", description="对照组措施")
    outcome: str = Field(default="", description="主要疗效或安全性结局")


class CurationDecision(BaseModel):
    """知识入库审核与临床要素提炼决策结果。

    Attributes:
        triage_decision: 初筛分类决策 (AUTO_PASS: 自动准入; NEEDS_REVIEW: 人工审核; REJECTED: 拒绝淘汰)。
        triage_reason: 初筛决策判定依据或淘汰原因。
        evidence_level: 循证医学证据等级 (A: 高质量多中心RCT/Meta; B: 单中心RCT/大型队列; C: 观察性研究/病例系列; D: 基础/动物实验/专家个人观点)。
        doctor_summary: 面向医护团队的专业版指南/文献循证摘要。
        patient_summary: 面向患端通俗易懂的疾病与用药科普摘要。
        pico: 结构化 PICO 要素。
        conflict_detected: 是否与现有同专病活跃条目存在核心临床推荐冲突。
        conflict_summary: 冲突点差异摘要。
        conflicting_doc_id: 发生冲突的既有文档ID（对应参考片段中的 doc_id）。
    """

    triage_decision: Literal["AUTO_PASS", "NEEDS_REVIEW", "REJECTED"] = Field(
        description="初筛决策：自动准入、人工审核或拒绝"
    )
    triage_reason: str = Field(default="", description="初筛决策依据或淘汰原因")
    evidence_level: Literal["A", "B", "C", "D"] = Field(default="B", description="循证证据等级")
    doctor_summary: str = Field(default="", description="医生专业版临床决策摘要")
    patient_summary: str = Field(default="", description="患者科普版通俗摘要")
    pico: PicoSummary = Field(default_factory=PicoSummary, description="PICO要素结构化总结")
    conflict_detected: bool = Field(default=False, description="是否与既有知识存在核心推荐冲突")
    conflict_summary: str = Field(default="", description="冲突差异要点说明")
    conflicting_doc_id: int | None = Field(default=None, description="冲突指向的既有文档ID（对应参考片段中的 doc_id）")
