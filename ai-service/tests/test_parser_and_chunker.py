import io
import docx
try:
    import pymupdf as fitz
except ImportError:
    import fitz
import openpyxl
import pytest

from app.knowledge.chunker import chunk_document, ChunkPayload
from app.knowledge.parser import parse_bytes, parse_qa_excel, ParsedDocument, ParsedSection


def test_markdown_section_path_and_chunking():
    md = "# 2型糖尿病指南\n## 血糖控制目标\n" + ("空腹血糖目标为4.4-7.0mmol/L。" * 80) + "\n### 老年患者\n适当放宽HbA1c目标至7.5%-8.0%。"
    parsed = parse_bytes("t2dm.md", md.encode("utf-8"))
    assert len(parsed.sections) >= 2
    chunks = chunk_document(parsed, max_words=120, overlap_words=20)
    assert len(chunks) >= 2
    assert any("2型糖尿病指南 > 血糖控制目标" in c.section_path for c in chunks)
    assert any("老年患者" in c.section_path for c in chunks)


def test_pdf_and_docx_and_excel_template_parsing():
    pdf_doc = fitz.open()
    page = pdf_doc.new_page()
    page.insert_text((72, 72), "Hypertension Guideline 2026\nTarget BP < 130/80 mmHg")
    pdf_bytes = pdf_doc.tobytes()
    pdf_doc.close()

    parsed_pdf = parse_bytes("htn.pdf", pdf_bytes)
    assert "Target BP < 130/80 mmHg" in parsed_pdf.raw_text
    assert parsed_pdf.sections[0].page_number == 1

    word_doc = docx.Document()
    word_doc.add_heading("随访规范", level=1)
    word_doc.add_paragraph("每日监测晨起血压。")
    buf = io.BytesIO()
    word_doc.save(buf)
    parsed_docx = parse_bytes("guide.docx", buf.getvalue())
    assert "每日监测晨起血压" in parsed_docx.raw_text

    wb = openpyxl.Workbook()
    ws = wb.active
    ws.append(["disease_code", "audience_scope", "question", "answer"])
    ws.append(["T2DM", "PATIENT_FRIENDLY", "低血糖怎么办", "立即补充15g快速升糖碳水并在15分钟后复测血糖。"])
    xbuf = io.BytesIO()
    wb.save(xbuf)
    wb.close()
    qa_rows = parse_qa_excel(xbuf.getvalue())
    assert len(qa_rows) == 1
    assert qa_rows[0]["disease_code"] == "T2DM"


def test_unsupported_format_raises_value_error():
    with pytest.raises(ValueError, match="Unsupported knowledge file format"):
        parse_bytes("invalid_file.xyz", b"some binary data")


def test_empty_markdown_and_plain_text():
    parsed_empty = parse_bytes("empty.txt", b"")
    assert parsed_empty.sections == []
    assert parsed_empty.title == "empty"

    parsed_plain = parse_bytes("plain.txt", "仅普通单行文本无标题".encode("utf-8"))
    assert len(parsed_plain.sections) == 1
    assert parsed_plain.sections[0].section_path == "plain"
    assert parsed_plain.sections[0].content == "仅普通单行文本无标题"


def test_chunk_document_with_max_tokens_alias():
    md = "# 标题\n" + ("测试内容片段 " * 100)
    parsed = parse_bytes("test.md", md.encode("utf-8"))
    chunks = chunk_document(parsed, max_tokens=50, overlap_tokens=10)
    assert len(chunks) > 1
    assert all(isinstance(c, ChunkPayload) for c in chunks)


def test_multi_h1_markdown_preserves_first_h1_title():
    md = "# 临床实践指南：2型糖尿病综合防治\n前言说明\n## 第一章 诊断标准\n标准正文\n# 附录 A 参考文献\n文献列表\n# 附录 B 专家组名单\n专家名单"
    parsed = parse_bytes("guide.md", md.encode("utf-8"))
    assert parsed.title == "临床实践指南：2型糖尿病综合防治"
    assert len(parsed.sections) == 4


def test_invalid_chunking_parameters_rejected():
    md = "# 测试\n正文内容"
    parsed = parse_bytes("test.md", md.encode("utf-8"))

    with pytest.raises(ValueError, match="Invalid chunking parameters"):
        chunk_document(parsed, max_words=100, overlap_words=100)

    with pytest.raises(ValueError, match="Invalid chunking parameters"):
        chunk_document(parsed, max_words=100, overlap_words=150)

    with pytest.raises(ValueError, match="Invalid chunking parameters"):
        chunk_document(parsed, max_words=0, overlap_words=0)

    with pytest.raises(ValueError, match="Invalid chunking parameters"):
        chunk_document(parsed, max_words=100, overlap_words=-5)

