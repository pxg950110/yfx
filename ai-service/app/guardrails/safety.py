"""医疗安全防护与引用溯源检查模块。"""

from dataclasses import dataclass, field
import re


@dataclass(frozen=True)
class SafetyResult:
    """患者端安全前置检查评估结果。"""

    triggered: bool
    severity: str = "NONE"
    emergency_message: str = ""
    matched_reasons: list[str] = field(default_factory=list)


@dataclass(frozen=True)
class GroundingResult:
    """知识库引用溯源校验结果。"""

    valid: bool
    missing_chunk_ids: list[int] = field(default_factory=list)


class SafetyPreCheck:
    """患者端输入与体征数值前置确定性红线检查器。"""

    REDLINE_KEYWORDS: tuple[str, ...] = (
        "意识模糊",
        "昏迷",
        "酮症",
        "胸痛",
        "压榨感",
        "呼吸困难",
        "剧烈头痛",
        "视物模糊",
        "大汗淋漓",
        "抽搐",
    )

    def evaluate(self, text: str, metrics: dict[str, float] | None = None) -> SafetyResult:
        """评估患者端文本与体征指标是否触碰红线。

        Args:
            text: 患者输入文本或主诉
            metrics: 体征数据字典（如 fasting_glucose, sbp, dbp 等）

        Returns:
            SafetyResult: 安全检查判定结果
        """
        reasons: list[str] = []
        clean_text = text or ""
        for kw in self.REDLINE_KEYWORDS:
            if kw in clean_text:
                reasons.append(f"命中危急症状关键词: {kw}")

        if metrics:
            for key in ("fasting_glucose", "postprandial_glucose", "glucose"):
                if key in metrics and metrics[key] is not None:
                    val = float(metrics[key])
                    if val < 3.0 or val > 16.7:
                        reasons.append(f"血糖危急值 ({key}={val} mmol/L)")
            if "sbp" in metrics and metrics["sbp"] is not None and float(metrics["sbp"]) >= 180.0:
                reasons.append(f"收缩压危急值 (sbp={metrics['sbp']} mmHg)")
            if "dbp" in metrics and metrics["dbp"] is not None and float(metrics["dbp"]) >= 110.0:
                reasons.append(f"舒张压危急值 (dbp={metrics['dbp']} mmHg)")

        if reasons:
            return SafetyResult(
                triggered=True,
                severity="CRITICAL",
                emergency_message="【紧急医疗警示】检测到危急症状或指标异常，请立即前往最近急诊就医或拨打急救电话（120），系统已同步通知您的主管医生！",
                matched_reasons=reasons,
            )
        return SafetyResult(triggered=False)


class CitationGroundingChecker:
    """校验模型回答中的知识引用 chunk_id 是否真实存在于检索结果。"""

    CHUNK_TAG_RE: re.Pattern[str] = re.compile(r"\[chunk:(\d+)\]")

    def verify(self, answer_text: str, allowed_chunk_ids: set[int]) -> GroundingResult:
        """校验回答文本中所引用的所有 chunk 标识是否均在合法集合中。

        Args:
            answer_text: 模型生成的回答文本
            allowed_chunk_ids: 允许/本次检索召回的 chunk ID 集合

        Returns:
            GroundingResult: 溯源校验结果
        """
        cited = {int(m.group(1)) for m in self.CHUNK_TAG_RE.finditer(answer_text or "")}
        missing = sorted(cid for cid in cited if cid not in allowed_chunk_ids)
        return GroundingResult(valid=len(missing) == 0, missing_chunk_ids=missing)
