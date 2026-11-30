package com.yfx.clinical.service;

import com.yfx.clinical.dto.CreateConnectorRequest;
import com.yfx.clinical.dto.DataIngestionBatchResponse;
import com.yfx.clinical.dto.DataSourceConnectorResponse;
import com.yfx.clinical.entity.DataIngestionBatch;
import com.yfx.clinical.entity.DataSourceConnector;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.DataIngestionBatchRepository;
import com.yfx.clinical.repository.DataSourceConnectorRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 临床数据源连接器调度与增量同步服务测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ClinicalConnectorSyncServiceTest {

    @Autowired
    private ClinicalConnectorSyncService connectorSyncService;

    @Autowired
    private DataSourceConnectorRepository connectorRepository;

    @Autowired
    private DataIngestionBatchRepository batchRepository;

    @Autowired
    private RawClinicalEventRepository rawEventRepository;

    @Test
    @DisplayName("HIS_DB_VIEW 连接器严格校验只读 SQL，拒绝非 SELECT 语句")
    void testHisDbViewRejectsNonSelectSql() {
        // 拒绝 DELETE
        CreateConnectorRequest deleteReq = new CreateConnectorRequest(
                "TEST-HIS-DELETE",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "jdbc:postgresql://localhost:5432/his_db",
                "{\"sql\": \"DELETE FROM clinical_encounter WHERE id = 1\"}",
                "0 */30 * * * *",
                "updated_at",
                null,
                Boolean.TRUE
        );
        assertThrows(IllegalArgumentException.class, () -> connectorSyncService.createConnector(deleteReq));

        // 拒绝 DROP TABLE
        CreateConnectorRequest dropReq = new CreateConnectorRequest(
                "TEST-HIS-DROP",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "jdbc:postgresql://localhost:5432/his_db",
                "{\"sql\": \"DROP TABLE patients\"}",
                "0 */30 * * * *",
                "updated_at",
                null,
                Boolean.TRUE
        );
        assertThrows(IllegalArgumentException.class, () -> connectorSyncService.createConnector(dropReq));

        // 拒绝包含分号的多语句注入
        CreateConnectorRequest multiReq = new CreateConnectorRequest(
                "TEST-HIS-MULTI",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "jdbc:postgresql://localhost:5432/his_db",
                "{\"sql\": \"SELECT * FROM v_patient; TRUNCATE TABLE v_patient;\"}",
                "0 */30 * * * *",
                "updated_at",
                null,
                Boolean.TRUE
        );
        assertThrows(IllegalArgumentException.class, () -> connectorSyncService.createConnector(multiReq));

        // 允许合法的只读 SELECT 查询
        CreateConnectorRequest validReq = new CreateConnectorRequest(
                "TEST-HIS-VALID",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "mock://his-view",
                "{\"sql\": \"SELECT patient_id, encounter_no, updated_at FROM v_patient_encounter WHERE updated_at > :watermark\"}",
                "0 */30 * * * *",
                "updated_at",
                null,
                Boolean.TRUE
        );
        DataSourceConnectorResponse created = connectorSyncService.createConnector(validReq);
        assertThat(created).isNotNull();
        assertThat(created.name()).isEqualTo("TEST-HIS-VALID");
    }

    @Test
    @DisplayName("连接器响应 DTO 自动脱敏密码、token 与 secret 等敏感凭据")
    void testMaskSensitiveCredentialsInConfigJson() {
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-MASK-CONN",
                DataSourceConnector.TYPE_LIS_API,
                "mock://lis-api",
                "{\"username\": \"admin\", \"password\": \"my-super-secret-password\", \"token\": \"bearer-token-123\", \"apiKey\": \"key-999\"}",
                "0 */30 * * * *",
                "updated_at",
                null,
                Boolean.TRUE
        );
        DataSourceConnectorResponse resp = connectorSyncService.createConnector(req);
        assertThat(resp.configJson()).doesNotContain("my-super-secret-password");
        assertThat(resp.configJson()).doesNotContain("bearer-token-123");
        assertThat(resp.configJson()).doesNotContain("key-999");
        assertThat(resp.configJson()).contains("******");
        assertThat(resp.configJson()).contains("admin");
    }

    @Test
    @DisplayName("测试连接器连接状态与开关切换")
    void testConnectorTestAndToggle() {
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-TOGGLE-CONN",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "mock://his-view"
        );
        DataSourceConnectorResponse created = connectorSyncService.createConnector(req);
        assertThat(created.enabled()).isTrue();

        // 连通性测试
        Map<String, Object> testResult = connectorSyncService.testConnector(created.id());
        assertThat(testResult).isNotNull();
        assertThat(testResult.get("status")).isEqualTo("SUCCESS");

        // 切换开关
        DataSourceConnectorResponse toggled = connectorSyncService.toggleConnector(created.id());
        assertThat(toggled.enabled()).isFalse();

        DataSourceConnectorResponse toggledBack = connectorSyncService.toggleConnector(created.id());
        assertThat(toggledBack.enabled()).isTrue();
    }

    @Test
    @DisplayName("syncConnector 增量同步 HIS_DB_VIEW 数据包、落库 raw_clinical_event 并记录批次台账")
    void testSyncConnectorHisDbViewIncremental() {
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-HIS-SYNC-CONN",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "mock://his-view"
        );
        DataSourceConnectorResponse conn = connectorSyncService.createConnector(req);

        // 首次同步抽取
        DataIngestionBatchResponse batch1 = connectorSyncService.syncConnector(conn.id());
        assertThat(batch1).isNotNull();
        assertThat(batch1.status()).isEqualTo(DataIngestionBatch.STATUS_COMPLETED);
        assertThat(batch1.sourceFormat()).isEqualTo("DB_PULL");
        assertThat(batch1.totalRecords()).isGreaterThan(0);
        assertThat(batch1.autoCommitted()).isGreaterThan(0);

        // 验证连接器水位线推进
        DataSourceConnector updatedConn = connectorRepository.findById(conn.id()).orElseThrow();
        assertThat(updatedConn.getWatermarkValue()).isNotNull();
        assertThat(updatedConn.getLastSyncAt()).isNotNull();
        assertThat(updatedConn.getTotalIngested()).isGreaterThan(0L);

        // 验证 raw_clinical_event 写入与幂等性
        List<RawClinicalEvent> rawEvents = rawEventRepository.findByProcessStatus(RawClinicalEvent.STATUS_PROCESSED);
        assertThat(rawEvents).isNotEmpty();

        // 二次同步幂等测试
        DataIngestionBatchResponse batch2 = connectorSyncService.syncConnector(conn.id());
        assertThat(batch2).isNotNull();
        assertThat(batch2.status()).isEqualTo(DataIngestionBatch.STATUS_COMPLETED);
    }

    @Test
    @DisplayName("syncConnector 支持 LIS_API 与 FHIR_R4 数据源抽取并标记 API_PULL")
    void testSyncLisAndFhirConnectors() {
        // LIS API
        CreateConnectorRequest lisReq = new CreateConnectorRequest(
                "TEST-LIS-SYNC",
                DataSourceConnector.TYPE_LIS_API,
                "mock://lis-api"
        );
        DataSourceConnectorResponse lisConn = connectorSyncService.createConnector(lisReq);
        DataIngestionBatchResponse lisBatch = connectorSyncService.syncConnector(lisConn.id());
        assertThat(lisBatch.sourceFormat()).isEqualTo("API_PULL");
        assertThat(lisBatch.status()).isEqualTo(DataIngestionBatch.STATUS_COMPLETED);

        // FHIR R4
        CreateConnectorRequest fhirReq = new CreateConnectorRequest(
                "TEST-FHIR-SYNC",
                DataSourceConnector.TYPE_FHIR_R4,
                "mock://fhir-r4"
        );
        DataSourceConnectorResponse fhirConn = connectorSyncService.createConnector(fhirReq);
        DataIngestionBatchResponse fhirBatch = connectorSyncService.syncConnector(fhirConn.id());
        assertThat(fhirBatch.sourceFormat()).isEqualTo("API_PULL");
        assertThat(fhirBatch.status()).isEqualTo(DataIngestionBatch.STATUS_COMPLETED);

        // 批次台账列表查询
        List<DataIngestionBatchResponse> batches = connectorSyncService.listBatches();
        assertThat(batches).hasSizeGreaterThanOrEqualTo(2);
    }
}
