import httpx
import pytest

from app.knowledge.connectors import (
    ClinicalTrialsConnector,
    FetchedKnowledgeItem,
    PubMedConnector,
    RssWebWatcher,
    UrlImporter,
    WatchFolderScanner,
)


def test_pubmed_connector_parses_esearch_and_efetch_xml():
    esearch_json = {"esearchresult": {"idlist": ["39000001"]}}
    efetch_xml = """<?xml version="1.0"?>
    <PubmedArticleSet>
      <PubmedArticle>
        <MedlineCitation>
          <PMID>39000001</PMID>
          <Article>
            <Journal><JournalIssue><PubDate><Year>2026</Year></PubDate></JournalIssue></Journal>
            <ArticleTitle>SGLT2 inhibitors in T2DM with CKD</ArticleTitle>
            <Abstract><AbstractText>Randomized trial showing 30% reduction in progression.</AbstractText></Abstract>
            <PublicationTypeList><PublicationType>Randomized Controlled Trial</PublicationType></PublicationTypeList>
          </Article>
        </MedlineCitation>
        <PubmedData><ArticleIdList><ArticleId IdType="doi">10.1000/test</ArticleId></ArticleIdList></PubmedData>
      </PubmedArticle>
    </PubmedArticleSet>"""

    def handler(req: httpx.Request) -> httpx.Response:
        if "esearch.fcgi" in str(req.url):
            return httpx.Response(200, json=esearch_json)
        if "efetch.fcgi" in str(req.url):
            return httpx.Response(200, text=efetch_xml)
        return httpx.Response(404)

    client = httpx.Client(transport=httpx.MockTransport(handler))
    items = PubMedConnector(http_client=client).fetch_recent("Type 2 Diabetes", max_items=5)
    assert len(items) == 1
    assert items[0].pmid == "39000001"
    assert items[0].authority_tier == 2
    assert "30% reduction" in items[0].raw_content


def test_rss_watcher_trials_url_importer_and_watch_folder(tmp_path):
    rss_xml = """<?xml version="1.0"?><rss><channel><item>
      <title>ADA 2026 Standards Update</title>
      <link>https://diabetesjournals.org/ada-2026</link>
      <description>Updated HbA1c targets for elderly adults.</description>
    </item></channel></rss>"""
    trials_json = {
        "studies": [
            {
                "protocolSection": {
                    "identificationModule": {"nctId": "NCT06000001", "briefTitle": "Novel GLP-1 Trial"},
                    "statusModule": {"overallStatus": "RECRUITING"},
                    "descriptionModule": {"briefSummary": "Phase 3 study in T2DM."},
                }
            }
        ]
    }

    def handler(req: httpx.Request) -> httpx.Response:
        url = str(req.url)
        if "rss" in url:
            return httpx.Response(200, text=rss_xml)
        if "clinicaltrials.gov" in url:
            return httpx.Response(200, json=trials_json)
        if "guide.html" in url:
            return httpx.Response(
                200,
                text="<html><title>ESC HTN</title><body><p>BP target &lt; 130/80.</p></body></html>",
                headers={"content-type": "text/html"},
            )
        return httpx.Response(404)

    client = httpx.Client(transport=httpx.MockTransport(handler))
    rss_items = RssWebWatcher(http_client=client).fetch_feed("https://example.org/rss")
    assert len(rss_items) == 1 and rss_items[0].authority_tier == 1

    trial_items = ClinicalTrialsConnector(http_client=client).fetch_trials("Diabetes", max_items=3)
    assert len(trial_items) == 1 and "NCT06000001" in trial_items[0].title

    url_item = UrlImporter(http_client=client).fetch_url(
        "https://example.org/guide.html", disease_code="HTN", authority_tier=1
    )
    assert "BP target" in url_item.raw_content

    (tmp_path / "local_guide.md").write_text("# 本地高血压指南\n建议限盐<5g/日。", encoding="utf-8")
    folder_items = WatchFolderScanner(tmp_path).scan()
    assert len(folder_items) == 1


def test_url_importer_ssrf_guard():
    importer = UrlImporter()
    with pytest.raises(ValueError, match="Only http:// and https:// are allowed"):
        importer.fetch_url("file:///etc/passwd", disease_code="HTN")

    with pytest.raises(ValueError, match="Only http:// and https:// are allowed"):
        importer.fetch_url("ftp://example.com/guide.pdf", disease_code="HTN")

    with pytest.raises(ValueError, match="Only http:// and https:// are allowed"):
        importer.fetch_url("javascript:alert(1)", disease_code="HTN")

    with pytest.raises(ValueError, match="Only http:// and https:// are allowed"):
        importer.fetch_url("/relative/path", disease_code="HTN")


def test_url_importer_pdf_handling():
    try:
        import pymupdf as fitz
    except ImportError:
        import fitz

    pdf_doc = fitz.open()
    page = pdf_doc.new_page()
    page.insert_text((72, 72), "PDF Clinical Guideline\nBlood pressure thresholds.")
    pdf_bytes = pdf_doc.tobytes()
    pdf_doc.close()

    def handler(req: httpx.Request) -> httpx.Response:
        return httpx.Response(200, content=pdf_bytes, headers={"content-type": "application/pdf"})

    client = httpx.Client(transport=httpx.MockTransport(handler))
    importer = UrlImporter(http_client=client)
    item = importer.fetch_url("https://example.org/guideline.pdf", disease_code="HTN", authority_tier=1)
    assert item.doc_type == "GUIDELINE"
    assert "Blood pressure thresholds" in item.raw_content


def test_malformed_xml_handling():
    def handler(req: httpx.Request) -> httpx.Response:
        if "esearch.fcgi" in str(req.url):
            return httpx.Response(200, json={"esearchresult": {"idlist": ["12345"]}})
        return httpx.Response(200, text="<invalid xml unmatched tag")

    client = httpx.Client(transport=httpx.MockTransport(handler))

    with pytest.raises(ValueError, match="Malformed"):
        PubMedConnector(http_client=client).fetch_recent("test")

    with pytest.raises(ValueError, match="Malformed"):
        RssWebWatcher(http_client=client).fetch_feed("https://example.org/bad-feed.xml")


def test_http_error_status_raised():
    def handler(req: httpx.Request) -> httpx.Response:
        return httpx.Response(429, text="Rate limit exceeded")

    client = httpx.Client(transport=httpx.MockTransport(handler))

    with pytest.raises(httpx.HTTPStatusError):
        PubMedConnector(http_client=client).fetch_recent("query")

    with pytest.raises(httpx.HTTPStatusError):
        RssWebWatcher(http_client=client).fetch_feed("https://example.org/feed")

    with pytest.raises(httpx.HTTPStatusError):
        ClinicalTrialsConnector(http_client=client).fetch_trials("condition")

    with pytest.raises(httpx.HTTPStatusError):
        UrlImporter(http_client=client).fetch_url("https://example.org/guide", disease_code="T2DM")


def test_client_lifecycle_and_context_manager():
    # Internally created client is closed by close() or context manager
    connector = PubMedConnector()
    assert connector._owns_client is True
    assert not connector._client.is_closed
    connector.close()
    assert connector._client.is_closed

    with RssWebWatcher() as watcher:
        assert watcher._owns_client is True
        assert not watcher._client.is_closed
    assert watcher._client.is_closed

    # External client is NOT closed when connector is closed
    external_client = httpx.Client()
    with ClinicalTrialsConnector(http_client=external_client) as ct:
        assert ct._owns_client is False
    assert not external_client.is_closed
    external_client.close()


def test_pubmed_connector_empty_results():
    def handler(req: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"esearchresult": {"idlist": []}})

    client = httpx.Client(transport=httpx.MockTransport(handler))
    items = PubMedConnector(http_client=client).fetch_recent("nonexistent disease")
    assert items == []


def test_watch_folder_scanner_nonexistent_and_filtering(tmp_path):
    scanner = WatchFolderScanner(tmp_path / "does_not_exist")
    assert scanner.scan() == []

    (tmp_path / "ignore.bin").write_bytes(b"\x00\x01\x02")
    (tmp_path / "valid.txt").write_text("高血压健康宣教内容", encoding="utf-8")
    valid_scanner = WatchFolderScanner(tmp_path)
    items = valid_scanner.scan()
    assert len(items) == 1
    assert "高血压健康宣教内容" in items[0].raw_content


def test_html_cleaning_removes_scripts_and_styles():
    html_content = """
    <html>
      <head>
        <title>Hypertension Guide</title>
        <style type="text/css">
          body { color: red; }
          .hidden-alert { display: none; }
        </style>
      </head>
      <body>
        <script>
          const token = "xss_injection_token_12345";
          console.log(token);
        </script>
        <h1>Target Blood Pressure</h1>
        <p>Maintain BP &lt; 130/80 mmHg.</p>
        <script type="text/javascript">
          alert("malicious script");
        </script>
      </body>
    </html>
    """

    def handler(req: httpx.Request) -> httpx.Response:
        return httpx.Response(200, text=html_content, headers={"content-type": "text/html"})

    client = httpx.Client(transport=httpx.MockTransport(handler))
    importer = UrlImporter(http_client=client)
    item = importer.fetch_url("https://example.org/guide.html", disease_code="HTN")

    assert "Target Blood Pressure" in item.raw_content
    assert "Maintain BP < 130/80 mmHg." in item.raw_content
    assert "xss_injection_token" not in item.raw_content
    assert "color: red" not in item.raw_content
    assert "display: none" not in item.raw_content
    assert "malicious script" not in item.raw_content


def test_url_importer_pdf_with_query_params():
    try:
        import pymupdf as fitz
    except ImportError:
        import fitz

    pdf_doc = fitz.open()
    page = pdf_doc.new_page()
    page.insert_text((72, 72), "Query Param PDF Guideline\nTarget HbA1c < 7.0%")
    pdf_bytes = pdf_doc.tobytes()
    pdf_doc.close()

    def handler(req: httpx.Request) -> httpx.Response:
        # Note: generic content-type, relies on url path ending in .pdf despite query parameters
        return httpx.Response(200, content=pdf_bytes, headers={"content-type": "application/octet-stream"})

    client = httpx.Client(transport=httpx.MockTransport(handler))
    importer = UrlImporter(http_client=client)
    item = importer.fetch_url(
        "https://example.org/downloads/guideline.pdf?download=true&auth=token123",
        disease_code="T2DM",
        authority_tier=1,
    )
    assert item.doc_type == "GUIDELINE"
    assert "Target HbA1c < 7.0%" in item.raw_content


def test_watch_folder_scanner_skips_corrupted_file(tmp_path):
    # Corrupt PDF file with invalid binary data
    (tmp_path / "corrupt.pdf").write_bytes(b"BROKEN_NOT_A_REAL_PDF_DATA_HERE")
    # Valid markdown file
    (tmp_path / "valid.md").write_text("# 规范指南\n成人高血压防治规范。", encoding="utf-8")

    scanner = WatchFolderScanner(tmp_path)
    items = scanner.scan()
    assert len(items) == 1
    assert items[0].title == "规范指南"
    assert "成人高血压防治规范" in items[0].raw_content

