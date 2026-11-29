"""知识库文档解析器与问答模板导入模块。

支持 Markdown、PDF、Word (.docx)、纯文本格式解析，以及 Excel 问答模板解析。
"""

import hashlib
import io
import re
from dataclasses import dataclass
from pathlib import Path

import docx
try:
    import pymupdf as fitz
except ImportError:
    import fitz
import openpyxl


@dataclass(frozen=True)
class ParsedSection:
    """文档章节分段数据模型。

    Attributes:
        section_path: 章节层级路径，例如 "糖尿病指南 > 血糖控制目标"。
        content: 章节正文文本。
        page_number: 所在页码（PDF 文档生效，其他格式为 None）。
    """

    section_path: str
    content: str
    page_number: int | None = None


@dataclass(frozen=True)
class ParsedDocument:
    """已解析的完整文档模型。

    Attributes:
        title: 文档标题。
        sections: 章节切分列表。
        raw_text: 原始提取文本全量内容。
        content_hash: 文档内容的 SHA-256 哈希值。
    """

    title: str
    sections: list[ParsedSection]
    raw_text: str
    content_hash: str

    @property
    def raw_content(self) -> str:
        """原始提取文本内容的别名，兼容 raw_content 访问。"""
        return self.raw_text


def compute_sha256(text: str) -> str:
    """计算输入字符串的 SHA-256 哈希值。

    Args:
        text: 待计算哈希的文本。

    Returns:
        64 位十六进制哈希摘要字符串。
    """
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def _parse_markdown(text: str, default_title: str) -> ParsedDocument:
    """解析 Markdown 及纯文本格式文档。

    根据 `#` 至 `######` 标题层级维护路径栈，切分各章节正文。

    Args:
        text: Markdown 或纯文本内容。
        default_title: 默认文档标题。

    Returns:
        解析后的 ParsedDocument 实例。
    """
    stack: list[tuple[int, str]] = []
    sections: list[ParsedSection] = []
    buf: list[str] = []
    current_path = default_title
    first_h1: str | None = None
    first_heading: str | None = None

    for line in text.splitlines():
        m = re.match(r"^(#{1,6})\s+(.+)$", line.strip())
        if m:
            if buf:
                body = "\n".join(buf).strip()
                if body:
                    sections.append(ParsedSection(section_path=current_path, content=body))
                buf.clear()
            level = len(m.group(1))
            heading = m.group(2).strip()
            if first_heading is None:
                first_heading = heading
            if level == 1 and first_h1 is None:
                first_h1 = heading
            stack = [item for item in stack if item[0] < level]
            stack.append((level, heading))
            current_path = " > ".join(h for _, h in stack)
        else:
            buf.append(line)

    if buf:
        body = "\n".join(buf).strip()
        if body:
            sections.append(ParsedSection(section_path=current_path, content=body))

    if not sections and text.strip():
        sections.append(ParsedSection(section_path=default_title, content=text.strip()))

    title = first_h1 or first_heading or (stack[0][1] if stack else default_title)
    return ParsedDocument(title=title, sections=sections, raw_text=text, content_hash=compute_sha256(text))


def _parse_pdf(data: bytes, default_title: str) -> ParsedDocument:
    """解析 PDF 格式文档。

    使用 PyMuPDF (fitz) 按页提取文本内容并正确关闭文件流资源。

    Args:
        data: PDF 文件二进制字节流。
        default_title: 默认文档标题。

    Returns:
        解析后的 ParsedDocument 实例。
    """
    sections: list[ParsedSection] = []
    all_pages: list[str] = []
    with fitz.open(stream=data, filetype="pdf") as doc:
        for idx, page in enumerate(doc, start=1):
            txt = page.get_text("text").strip()
            if txt:
                all_pages.append(txt)
                sections.append(ParsedSection(section_path=f"{default_title} > Page {idx}", content=txt, page_number=idx))

    raw = "\n\n".join(all_pages)
    return ParsedDocument(title=default_title, sections=sections, raw_text=raw, content_hash=compute_sha256(raw))


def _parse_docx(data: bytes, default_title: str) -> ParsedDocument:
    """解析 Word (.docx) 格式文档。

    遍历段落样式，识别 Heading 标题并归纳段落正文。

    Args:
        data: docx 文件二进制字节流。
        default_title: 默认文档标题。

    Returns:
        解析后的 ParsedDocument 实例。
    """
    word_doc = docx.Document(io.BytesIO(data))
    sections: list[ParsedSection] = []
    current_path = default_title
    buf: list[str] = []
    all_lines: list[str] = []

    for para in word_doc.paragraphs:
        txt = para.text.strip()
        if not txt:
            continue
        all_lines.append(txt)
        style_name = para.style.name if para.style else ""
        if style_name.startswith("Heading"):
            if buf:
                sections.append(ParsedSection(section_path=current_path, content="\n".join(buf)))
                buf.clear()
            current_path = f"{default_title} > {txt}"
        else:
            buf.append(txt)

    if buf:
        sections.append(ParsedSection(section_path=current_path, content="\n".join(buf)))

    raw = "\n".join(all_lines)
    return ParsedDocument(title=default_title, sections=sections, raw_text=raw, content_hash=compute_sha256(raw))


def parse_bytes(filename: str, content: bytes) -> ParsedDocument:
    """根据文件后缀解析二进制文档内容。

    Args:
        filename: 文件名（用于识别文件扩展名与默认标题）。
        content: 文件二进制数据。

    Returns:
        解析后的 ParsedDocument 结构化数据。

    Raises:
        ValueError: 当遇到不受支持的文件格式时抛出异常。
    """
    ext = Path(filename).suffix.lower()
    stem = Path(filename).stem
    if ext in {".md", ".markdown", ".txt"}:
        return _parse_markdown(content.decode("utf-8", errors="replace"), stem)
    if ext == ".pdf":
        return _parse_pdf(content, stem)
    if ext == ".docx":
        return _parse_docx(content, stem)
    raise ValueError(f"Unsupported knowledge file format: {ext}")


def parse_qa_excel(content: bytes) -> list[dict[str, str]]:
    """解析 Excel 问答对知识库导入模板。

    读取 Excel 第一个活动工作表，根据首行表头匹配每一行的字段，
    筛选出 question 和 answer 均非空的问答记录，并确保正确关闭工作簿句柄。

    Args:
        content: Excel 文件二进制数据 (.xlsx)。

    Returns:
        包含各问答行字典的列表。
    """
    wb = openpyxl.load_workbook(io.BytesIO(content), read_only=True, data_only=True)
    try:
        ws = wb.active
        if ws is None:
            return []
        rows = list(ws.iter_rows(values_only=True))
        if not rows:
            return []
        headers = [str(h).strip() if h is not None else "" for h in rows[0]]
        items: list[dict[str, str]] = []
        for row in rows[1:]:
            if not any(row):
                continue
            record = {
                headers[i]: (str(row[i]).strip() if i < len(row) and row[i] is not None else "")
                for i in range(len(headers))
            }
            if record.get("question") and record.get("answer"):
                items.append(record)
        return items
    finally:
        wb.close()
