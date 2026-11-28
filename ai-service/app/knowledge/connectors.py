"""多源医学知识连接器模块。

提供针对 PubMed/PMC、RSS/Web 监控、ClinicalTrials.gov、URL 网页导入及本地监控文件夹（Watch Folder）
的数据获取与标准化模型转化能力。
"""

from dataclasses import dataclass
from html import unescape
import logging
from pathlib import Path
import re
from typing import Any
from urllib.parse import urlparse
import xml.etree.ElementTree as ET

import httpx

from app.knowledge.parser import parse_bytes

logger = logging.getLogger(__name__)


def _clean_html(html_text: str) -> str:
    """清洗 HTML 文本，剔除 script、style 标签块及其内容，并去除多余标签与空格。"""
    if not html_text:
        return ""
    text = re.sub(r"<script[^>]*>.*?</script>", " ", html_text, flags=re.DOTALL | re.IGNORECASE)
    text = re.sub(r"<style[^>]*>.*?</style>", " ", text, flags=re.DOTALL | re.IGNORECASE)
    text = re.sub(r"<[^>]+>", " ", text)
    text = unescape(text)
    return re.sub(r"\s+", " ", text).strip()


@dataclass(frozen=True)
class FetchedKnowledgeItem:
    """外部或本地抓取获取的标准知识条目数据模型。

    Attributes:
        title: 知识条目标题。
        raw_content: 原始正文文本内容。
        source_type: 数据源类型（PUBMED、RSS_WATCHER、CLINICAL_TRIAL、URL_IMPORT、WATCH_FOLDER）。
        doc_type: 文档类型（GUIDELINE、LITERATURE、TRIAL 等）。
        authority_tier: 权威度层级（1 为最高权威指南；2 为高质量文献/RCT；3 为临床试验/其他）。
        evidence_level: 证据级别（A、B、C 等）。
        publish_year: 发表年份。
        source_url: 来源 URL 地址或本地文件系统路径。
        pmid: PubMed 文章唯一标识符（可选）。
        doi: 数字对象标识符（可选）。
    """

    title: str
    raw_content: str
    source_type: str
    doc_type: str
    authority_tier: int
    evidence_level: str
    publish_year: int
    source_url: str | None = None
    pmid: str | None = None
    doi: str | None = None


class PubMedConnector:
    """PubMed / PMC 医疗文献检索与抓取连接器。

    使用 NCBI E-utilities (esearch & efetch) 接口按关键词检索并解析 XML 文献元数据与摘要。
    """

    ESEARCH_URL = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi"
    EFETCH_URL = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi"

    def __init__(self, http_client: httpx.Client | None = None, api_key: str | None = None) -> None:
        """初始化 PubMed 连接器。

        Args:
            http_client: 可选外部注入的 HTTP 客户端实例；若为空则内部创建并负责生命周期管理。
            api_key: 可选 NCBI API 密钥，用于提升并发请求限流阈值。
        """
        self._owns_client = http_client is None
        self._client = http_client or httpx.Client(timeout=20.0)
        self._api_key = api_key

    def close(self) -> None:
        """关闭内部创建的 HTTP 客户端连接。"""
        if self._owns_client and not self._client.is_closed:
            self._client.close()

    def __enter__(self) -> "PubMedConnector":
        return self

    def __exit__(self, exc_type: Any, exc_val: Any, exc_tb: Any) -> None:
        self.close()

    def fetch_recent(self, query: str, max_items: int = 10) -> list[FetchedKnowledgeItem]:
        """检索并抓取指定关键词相关的最近医学文献。

        Args:
            query: 检索关键词或表达式（如 "Type 2 Diabetes"）。
            max_items: 最多获取文献条目数。

        Returns:
            标准化抓取知识条目列表。

        Raises:
            httpx.HTTPStatusError: 当请求遇到 HTTP 4xx/5xx 状态码时抛出。
            ValueError: 当返回的 XML 结构格式非法破损时抛出。
        """
        params: dict[str, str | int] = {
            "db": "pubmed",
            "term": query,
            "retmax": max_items,
            "retmode": "json",
            "sort": "pub date",
        }
        if self._api_key:
            params["api_key"] = self._api_key

        search_resp = self._client.get(self.ESEARCH_URL, params=params)
        search_resp.raise_for_status()

        id_list = search_resp.json().get("esearchresult", {}).get("idlist", [])
        if not id_list:
            return []

        fetch_params: dict[str, str] = {
            "db": "pubmed",
            "id": ",".join(id_list),
            "retmode": "xml",
        }
        if self._api_key:
            fetch_params["api_key"] = self._api_key

        fetch_resp = self._client.get(self.EFETCH_URL, params=fetch_params)
        fetch_resp.raise_for_status()
        return self._parse_pubmed_xml(fetch_resp.text)

    @staticmethod
    def _parse_pubmed_xml(xml_text: str) -> list[FetchedKnowledgeItem]:
        """解析 NCBI efetch 返回的 PubMedArticleSet XML 文本。

        Args:
            xml_text: XML 格式文献集合字符串。

        Returns:
            解析后的知识条目列表。

        Raises:
            ValueError: 当 XML 结构解析失败时抛出。
        """
        try:
            root = ET.fromstring(xml_text)
        except ET.ParseError as exc:
            logger.warning("PubMed XML parse error: %s", exc)
            raise ValueError(f"Malformed PubMed XML response: {exc}") from exc

        items: list[FetchedKnowledgeItem] = []
        for article in root.findall(".//PubmedArticle"):
            pmid = (article.findtext(".//MedlineCitation/PMID") or "").strip()

            title_el = article.find(".//ArticleTitle")
            title = "".join(title_el.itertext()).strip() if title_el is not None else "Untitled"

            abstract_parts = ["".join(ab.itertext()).strip() for ab in article.findall(".//AbstractText")]
            abstract = "\n".join(p for p in abstract_parts if p)

            year_txt = article.findtext(".//PubDate/Year")
            if not year_txt:
                medline_date = article.findtext(".//PubDate/MedlineDate") or ""
                m = re.search(r"\b(19\d\d|20\d\d)\b", medline_date)
                year = int(m.group(1)) if m else 2026
            else:
                year = int(year_txt) if year_txt.isdigit() else 2026

            pub_types = [pt.text or "" for pt in article.findall(".//PublicationType")]

            doi = None
            for aid in article.findall(".//ArticleId"):
                if aid.attrib.get("IdType") == "doi" and aid.text:
                    doi = aid.text.strip()

            is_guideline = any("Guideline" in t for t in pub_types)
            is_rct_or_meta = any(k in t for t in pub_types for k in ("Randomized Controlled Trial", "Meta-Analysis"))
            tier = 1 if is_guideline else (2 if is_rct_or_meta else 3)
            ev = "A" if (is_guideline or is_rct_or_meta) else "B"

            items.append(
                FetchedKnowledgeItem(
                    title=title,
                    raw_content=f"{title}\n\n{abstract}".strip(),
                    source_type="PUBMED",
                    doc_type="GUIDELINE" if is_guideline else "LITERATURE",
                    authority_tier=tier,
                    evidence_level=ev,
                    publish_year=year,
                    source_url=f"https://pubmed.ncbi.nlm.nih.gov/{pmid}/" if pmid else None,
                    pmid=pmid or None,
                    doi=doi,
                )
            )
        return items


class RssWebWatcher:
    """RSS / Web Feed 订阅监控连接器。

    支持定时抓取指南协会、医学期刊 RSS/Atom 订阅源，自动清洗 HTML 标签并生成规范条目。
    """

    def __init__(self, http_client: httpx.Client | None = None) -> None:
        """初始化 RSS 监控器。

        Args:
            http_client: 可选外部注入的 HTTP 客户端实例。
        """
        self._owns_client = http_client is None
        self._client = http_client or httpx.Client(timeout=20.0)

    def close(self) -> None:
        """关闭内部创建的 HTTP 客户端连接。"""
        if self._owns_client and not self._client.is_closed:
            self._client.close()

    def __enter__(self) -> "RssWebWatcher":
        return self

    def __exit__(self, exc_type: Any, exc_val: Any, exc_tb: Any) -> None:
        self.close()

    def fetch_feed(self, feed_url: str) -> list[FetchedKnowledgeItem]:
        """抓取并解析 RSS 或 Atom 订阅源中的最新内容。

        Args:
            feed_url: RSS/Atom 源地址。

        Returns:
            标准化抓取知识条目列表。

        Raises:
            httpx.HTTPStatusError: 当请求遇到 HTTP 4xx/5xx 状态码时抛出。
            ValueError: 当 RSS 订阅源 XML 格式不合法时抛出。
        """
        resp = self._client.get(feed_url)
        resp.raise_for_status()

        try:
            root = ET.fromstring(resp.text)
        except ET.ParseError as exc:
            logger.warning("RSS XML parse error: %s", exc)
            raise ValueError(f"Malformed RSS feed XML: {exc}") from exc

        items: list[FetchedKnowledgeItem] = []
        entries = root.findall(".//item")
        if not entries:
            entries = root.findall(".//{http://www.w3.org/2005/Atom}entry") or root.findall(".//entry")

        for entry in entries:
            title = (
                entry.findtext("title")
                or entry.findtext("{http://www.w3.org/2005/Atom}title")
                or "Guideline Update"
            ).strip()

            link = entry.findtext("link") or ""
            if not link:
                link_el = entry.find("{http://www.w3.org/2005/Atom}link") or entry.find("link")
                if link_el is not None:
                    link = link_el.attrib.get("href", "")
            if not link:
                link = feed_url
            link = link.strip()

            desc_raw = (
                entry.findtext("description")
                or entry.findtext("summary")
                or entry.findtext("{http://www.w3.org/2005/Atom}summary")
                or entry.findtext("content")
                or entry.findtext("{http://www.w3.org/2005/Atom}content")
                or ""
            )
            desc = _clean_html(desc_raw)

            items.append(
                FetchedKnowledgeItem(
                    title=title,
                    raw_content=f"{title}\n\n{desc}".strip(),
                    source_type="RSS_WATCHER",
                    doc_type="GUIDELINE",
                    authority_tier=1,
                    evidence_level="A",
                    publish_year=2026,
                    source_url=link,
                )
            )
        return items


class ClinicalTrialsConnector:
    """ClinicalTrials.gov 临床研究检索连接器。

    使用 ClinicalTrials.gov REST API v2 检索在研临床试验、招募状态及阶段摘要。
    """

    API_URL = "https://clinicaltrials.gov/api/v2/studies"

    def __init__(self, http_client: httpx.Client | None = None) -> None:
        """初始化临床试验连接器。

        Args:
            http_client: 可选外部注入的 HTTP 客户端实例。
        """
        self._owns_client = http_client is None
        self._client = http_client or httpx.Client(timeout=20.0)

    def close(self) -> None:
        """关闭内部创建的 HTTP 客户端连接。"""
        if self._owns_client and not self._client.is_closed:
            self._client.close()

    def __enter__(self) -> "ClinicalTrialsConnector":
        return self

    def __exit__(self, exc_type: Any, exc_val: Any, exc_tb: Any) -> None:
        self.close()

    def fetch_trials(self, condition: str, max_items: int = 10) -> list[FetchedKnowledgeItem]:
        """按疾病或适应症检索 ClinicalTrials.gov 上的临床研究记录。

        Args:
            condition: 疾病条件或关键词（例如 "Diabetes"、"Hypertension"）。
            max_items: 最多返回的试验研究条数。

        Returns:
            标准化抓取知识条目列表。

        Raises:
            httpx.HTTPStatusError: 当请求遇到 HTTP 4xx/5xx 状态码时抛出。
        """
        resp = self._client.get(self.API_URL, params={"query.cond": condition, "pageSize": max_items})
        resp.raise_for_status()

        items: list[FetchedKnowledgeItem] = []
        for study in resp.json().get("studies", []):
            ps = study.get("protocolSection", {})
            ident = ps.get("identificationModule", {})
            nct = ident.get("nctId", "")
            brief_title = ident.get("briefTitle", "Clinical Trial")
            title = f"[{nct}] {brief_title}".strip() if nct else brief_title.strip()
            summary = ps.get("descriptionModule", {}).get("briefSummary", "")
            status = ps.get("statusModule", {}).get("overallStatus", "")

            items.append(
                FetchedKnowledgeItem(
                    title=title,
                    raw_content=f"{title}\nStatus: {status}\n\n{summary}".strip(),
                    source_type="CLINICAL_TRIAL",
                    doc_type="TRIAL",
                    authority_tier=3,
                    evidence_level="B",
                    publish_year=2026,
                    source_url=f"https://clinicaltrials.gov/study/{nct}" if nct else None,
                )
            )
        return items


class UrlImporter:
    """指定 URL 单篇指南与网页抓取导入器。

    支持对网页 HTML 及线上 PDF 文档进行抓取、清洗与知识条目封装，内置 SSRF 协议安全防护。
    """

    def __init__(self, http_client: httpx.Client | None = None) -> None:
        """初始化 URL 导入器。

        Args:
            http_client: 可选外部注入的 HTTP 客户端实例。
        """
        self._owns_client = http_client is None
        self._client = http_client or httpx.Client(timeout=20.0, follow_redirects=True)

    def close(self) -> None:
        """关闭内部创建的 HTTP 客户端连接。"""
        if self._owns_client and not self._client.is_closed:
            self._client.close()

    def __enter__(self) -> "UrlImporter":
        return self

    def __exit__(self, exc_type: Any, exc_val: Any, exc_tb: Any) -> None:
        self.close()

    def fetch_url(self, url: str, disease_code: str, authority_tier: int = 1) -> FetchedKnowledgeItem:
        """抓取指定 URL 资源并解析为标准化知识条目。

        Args:
            url: 目标网页或 PDF 资源的 URL。
            disease_code: 关联疾病分类编码（如 "HTN"、"T2DM"）。
            authority_tier: 指南或文章权威度层级（默认 1）。

        Returns:
            标准化抓取知识条目。

        Raises:
            ValueError: 当 URL 协议非法（SSRF 防护，仅允许 http/https）时抛出。
            httpx.HTTPStatusError: 当请求遇到 HTTP 4xx/5xx 状态码时抛出。
        """
        parsed_url = urlparse(url)
        if parsed_url.scheme.lower() not in {"http", "https"} or not parsed_url.netloc:
            raise ValueError(f"Invalid or unsupported URL scheme: {url}. Only http:// and https:// are allowed.")

        resp = self._client.get(url)
        resp.raise_for_status()

        ctype = resp.headers.get("content-type", "").lower()
        if "pdf" in ctype or parsed_url.path.lower().endswith(".pdf"):
            parsed_doc = parse_bytes("imported.pdf", resp.content)
            return FetchedKnowledgeItem(
                title=parsed_doc.title,
                raw_content=parsed_doc.raw_content,
                source_type="URL_IMPORT",
                doc_type="GUIDELINE",
                authority_tier=authority_tier,
                evidence_level="A" if authority_tier == 1 else "B",
                publish_year=2026,
                source_url=url,
            )

        title_match = re.search(r"<title[^>]*>(.*?)</title>", resp.text, re.IGNORECASE | re.DOTALL)
        title = unescape(title_match.group(1)).strip() if title_match else f"{disease_code} Guideline"
        text = _clean_html(resp.text)

        return FetchedKnowledgeItem(
            title=title,
            raw_content=text,
            source_type="URL_IMPORT",
            doc_type="GUIDELINE",
            authority_tier=authority_tier,
            evidence_level="A" if authority_tier == 1 else "B",
            publish_year=2026,
            source_url=url,
        )


class WatchFolderScanner:
    """本地监控文件夹自动扫描器。

    监控指定本地文件夹中新置入的指南文档（PDF、Markdown、Word、TXT），自动解析为知识条目。
    """

    SUPPORTED_EXTS = {".pdf", ".md", ".markdown", ".txt", ".docx"}

    def __init__(self, folder: Path | str) -> None:
        """初始化监控文件夹扫描器。

        Args:
            folder: 待监控扫描的本地目录路径。
        """
        self._folder = Path(folder)

    def scan(self) -> list[FetchedKnowledgeItem]:
        """扫描监控目录下的所有支持格式文件并解析。

        Returns:
            标准化抓取知识条目列表。
        """
        if not self._folder.exists() or not self._folder.is_dir():
            return []

        results: list[FetchedKnowledgeItem] = []
        for path in sorted(self._folder.iterdir()):
            if path.is_file() and path.suffix.lower() in self.SUPPORTED_EXTS:
                try:
                    parsed = parse_bytes(path.name, path.read_bytes())
                    results.append(
                        FetchedKnowledgeItem(
                            title=parsed.title,
                            raw_content=parsed.raw_content,
                            source_type="WATCH_FOLDER",
                            doc_type="GUIDELINE",
                            authority_tier=1,
                            evidence_level="A",
                            publish_year=2026,
                            source_url=str(path),
                        )
                    )
                except Exception as exc:
                    logger.warning("Failed to parse file in watch folder %s: %s", path, exc)
                    continue
        return results
