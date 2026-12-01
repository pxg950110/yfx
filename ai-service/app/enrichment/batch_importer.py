"""多模态批量临床数据导入器。

支持解析 CSV、JSON（含简化 FHIR Bundle）、PDF（基于 PyMuPDF fitz）与 TXT 文本，
驱动全维实体抽取并对接 Core 服务实现自动化数据入库与人工审核分流。
"""

import csv
import io
import json
import logging
from pathlib import Path
import re

import fitz

from app.enrichment.comprehensive import ComprehensiveEnrichmentService

logger = logging.getLogger(__name__)


def _decode_bytes(data: bytes) -> str:
    """尝试以 UTF-8、GBK 或 Latin1 解码原始字节流。"""
    for enc in ("utf-8", "utf-8-sig", "gbk", "gb18030", "latin1"):
        try:
            return data.decode(enc)
        except (UnicodeDecodeError, LookupError):
            continue
    return data.decode("utf-8", errors="replace")


class MultimodalBatchImporter:
    """多模态临床文书与数据集批量导入处理器。"""

    SUPPORTED_EXTENSIONS = {".csv", ".json", ".pdf", ".txt"}

    def __init__(self, service: ComprehensiveEnrichmentService) -> None:
        self._service = service

    def parse_and_ingest(
        self,
        filename: str,
        data: bytes,
        disease_code: str = "T2DM",
        patient_id: int | None = None,
    ) -> dict:
        """解析多模态文件字节并批量提取落库。

        Args:
            filename: 上传的文件名（用于判断格式扩展名）。
            data: 文件的原始字节数据。
            disease_code: 专病编码。
            patient_id: 默认关联的患者 ID。

        Returns:
            批量导入结果统计与明细。

        Raises:
            ValueError: 当文件扩展名不在支持范围内时抛出。
        """
        ext = Path(filename).suffix.lower()
        if ext not in self.SUPPORTED_EXTENSIONS:
            raise ValueError(
                f"Unsupported file format: {ext}. Supported formats are {', '.join(sorted(self.SUPPORTED_EXTENSIONS))}"
            )

        records_to_process: list[dict] = []

        if ext == ".csv":
            text = _decode_bytes(data)
            reader = csv.DictReader(io.StringIO(text))
            for row in reader:
                raw_text = (
                    row.get("raw_text")
                    or row.get("text")
                    or row.get("content")
                    or row.get("clinical_note")
                    or ", ".join(f"{k}: {v}" for k, v in row.items() if v)
                )
                pid = patient_id
                if "patient_id" in row and row["patient_id"]:
                    try:
                        pid = int(row["patient_id"])
                    except ValueError:
                        pass
                elif "patientId" in row and row["patientId"]:
                    try:
                        pid = int(row["patientId"])
                    except ValueError:
                        pass
                records_to_process.append({"raw_text": raw_text, "patient_id": pid})

        elif ext == ".json":
            text = _decode_bytes(data)
            obj = json.loads(text)
            if isinstance(obj, dict) and obj.get("resourceType") == "Bundle":
                # 简化 FHIR Bundle 解析
                entries = obj.get("entry", [])
                for entry in entries:
                    res = entry.get("resource", {})
                    # 查找 Composition 中的文本内容
                    found_text = ""
                    if res.get("resourceType") == "Composition":
                        for sec in res.get("section", []):
                            div = sec.get("text", {}).get("div")
                            if div:
                                found_text = div
                                break
                    if not found_text:
                        found_text = json.dumps(res, ensure_ascii=False)
                    records_to_process.append({"raw_text": found_text, "patient_id": patient_id})
            elif isinstance(obj, list):
                for item in obj:
                    if isinstance(item, str):
                        records_to_process.append({"raw_text": item, "patient_id": patient_id})
                    elif isinstance(item, dict):
                        raw_text = (
                            item.get("raw_text")
                            or item.get("text")
                            or item.get("content")
                            or json.dumps(item, ensure_ascii=False)
                        )
                        pid = item.get("patient_id") or item.get("patientId") or patient_id
                        records_to_process.append({"raw_text": raw_text, "patient_id": pid})
            elif isinstance(obj, dict):
                raw_text = (
                    obj.get("raw_text")
                    or obj.get("text")
                    or obj.get("content")
                    or json.dumps(obj, ensure_ascii=False)
                )
                pid = obj.get("patient_id") or obj.get("patientId") or patient_id
                records_to_process.append({"raw_text": raw_text, "patient_id": pid})

        elif ext == ".pdf":
            try:
                doc = fitz.open(stream=data, filetype="pdf")
            except Exception as exc:
                logger.warning("PDF 解析打开失败 (%s): %s", filename, exc)
                raise ValueError("无效或损坏的 PDF 文件") from exc
            try:
                pages_text: list[str] = []
                for page in doc:
                    txt = page.get_text()
                    if txt and txt.strip():
                        pages_text.append(txt.strip())
            except Exception as exc:
                logger.warning("PDF 内容解析失败 (%s): %s", filename, exc)
                raise ValueError("无效或损坏的 PDF 文件") from exc
            finally:
                doc.close()
            full_text = "\n\n".join(pages_text)
            records_to_process.append({"raw_text": full_text, "patient_id": patient_id})

        elif ext == ".txt":
            text = _decode_bytes(data)
            # 支持以 --- 或 === 分隔的批次文书
            splits = [s.strip() for s in re.split(r"\n[-=]{3,}\n", text) if s.strip()]
            if splits:
                for s in splits:
                    records_to_process.append({"raw_text": s, "patient_id": patient_id})
            else:
                records_to_process.append({"raw_text": text.strip(), "patient_id": patient_id})

        total_records = len(records_to_process)
        auto_committed = 0
        flagged_review = 0
        failed_records = 0
        items_result: list[dict] = []

        for idx, rec in enumerate(records_to_process):
            raw_text = rec["raw_text"]
            pid = rec.get("patient_id")
            try:
                res = self._service.process_bundle(
                    raw_text=raw_text,
                    disease_code=disease_code,
                    patient_id=pid,
                )
                route = res.get("route")
                if route == "AUTO_COMMITTED":
                    auto_committed += 1
                elif route == "FLAGGED_FOR_REVIEW":
                    flagged_review += 1
                items_result.append({
                    "index": idx,
                    "route": route,
                    "confidence": res.get("confidence"),
                    "status": "PROCESSED",
                })
            except Exception as exc:
                logger.warning("Failed processing record %d in %s: %s", idx, filename, exc)
                failed_records += 1
                items_result.append({
                    "index": idx,
                    "route": "FAILED",
                    "error": str(exc),
                    "status": "ERROR",
                })

        return {
            "filename": filename,
            "disease_code": disease_code,
            "total_records": total_records,
            "auto_committed": auto_committed,
            "flagged_review": flagged_review,
            "failed_records": failed_records,
            "items": items_result,
        }
