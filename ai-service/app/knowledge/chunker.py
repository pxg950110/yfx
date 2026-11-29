"""知识库文档切片器模块。

提供按章节层级路径保留结构上下文的切片功能，支持中英文混合分词和滑动窗口切片。
"""

from dataclasses import dataclass
import re

from app.knowledge.parser import ParsedDocument


@dataclass(frozen=True)
class ChunkPayload:
    """文档切片数据载荷。

    Attributes:
        chunk_index: 全局切片序号（从 0 开始）。
        section_path: 该切片所属的完整章节层级路径。
        page_number: 切片所在页码（PDF生效，无页码时为 None）。
        content: 切片文本正文内容。
    """

    chunk_index: int
    section_path: str
    page_number: int | None
    content: str


def _tokenize_units(text: str) -> list[str]:
    """对输入文本进行中英文混合切分单元提取。

    英文词组/数字/常见符号保持连续，中文字符按字切分，标点符号按块切分。

    Args:
        text: 待切分的文本。

    Returns:
        文本单元切片列表。
    """
    return re.findall(r"[A-Za-z0-9_.\-%/]+|[一-鿿]|[^\sA-Za-z0-9_一-鿿]+", text)


def chunk_document(
    parsed: ParsedDocument,
    max_words: int = 500,
    overlap_words: int = 80,
    max_tokens: int | None = None,
    overlap_tokens: int | None = None,
) -> list[ChunkPayload]:
    """对已解析的文档进行章节感知切片。

    遍历文档各章节，对于小于等于单块最大长度的章节直接作为一个切片输出；
    对于超长章节采用滑动窗口并保持重叠量进行安全拆分，完整保留 section_path。

    Args:
        parsed: 解析后的文档实例 ParsedDocument。
        max_words: 单个切片的最大单元字数（默认为 500）。
        overlap_words: 相邻切片的重叠单元字数（默认为 80）。
        max_tokens: max_words 的别名参数（若指定则优先覆盖 max_words）。
        overlap_tokens: overlap_words 的别名参数（若指定则优先覆盖 overlap_words）。

    Returns:
        生成的切片数据载荷列表。
    """
    if max_tokens is not None:
        max_words = max_tokens
    if overlap_tokens is not None:
        overlap_words = overlap_tokens

    if max_words <= 0 or overlap_words < 0 or overlap_words >= max_words:
        raise ValueError(
            f"Invalid chunking parameters: max_words={max_words}, overlap_words={overlap_words}. "
            f"Requirements: max_words > 0, overlap_words >= 0, overlap_words < max_words."
        )

    chunks: list[ChunkPayload] = []
    idx = 0
    step = max(1, max_words - overlap_words)

    for sec in parsed.sections:
        units = _tokenize_units(sec.content)
        if not units:
            continue
        if len(units) <= max_words:
            chunks.append(ChunkPayload(idx, sec.section_path, sec.page_number, sec.content))
            idx += 1
            continue

        pos = 0
        while pos < len(units):
            window = "".join(
                f" {u}"
                if (i > 0 and re.match(r"^[A-Za-z0-9]", u) and re.match(r"^[A-Za-z0-9]", units[pos + i - 1]))
                else u
                for i, u in enumerate(units[pos : pos + max_words])
            ).strip()
            if window:
                chunks.append(ChunkPayload(idx, sec.section_path, sec.page_number, window))
                idx += 1
            if pos + max_words >= len(units):
                break
            pos += step

    return chunks
