package com.yfx.clinical.service;

import com.yfx.clinical.dto.CreateConnectorRequest;
import com.yfx.clinical.dto.DataIngestionBatchResponse;
import com.yfx.clinical.dto.DataSourceConnectorResponse;
import com.yfx.clinical.entity.DataIngestionBatch;
import com.yfx.clinical.entity.DataSourceConnector;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.DataIngestionBatchRepository;
import com.yfx.clinical.repository.DataSourceConnectorRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import com.yfx.clinical.service.impl.SqlSafetyValidator;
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

    @Autowired
    private PatientProfileRepository profileRepository;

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

    @Test
    @DisplayName("非合法 JSON 格式 configJson 脱敏必须 Fail-Closed 遮盖，防止凭据泄露")
    void testMaskMalformedConfigJsonFailsClosed() {
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-MALFORMED-CONN",
                DataSourceConnector.TYPE_LIS_API,
                "mock://lis-api",
                "{\"password\": \"secret123\", bad_json",
                "0 */30 * * * *",
                "updated_at",
                null,
                Boolean.TRUE
        );
        DataSourceConnectorResponse resp = connectorSyncService.createConnector(req);
        assertThat(resp.configJson()).doesNotContain("secret123");
        assertThat(resp.configJson()).isEqualTo("[INVALID_CONFIG_REDACTED]");
    }

    @Test
    @DisplayName("事务隔离防冲突测试：单条数据包约束异常回滚不影响批次台账与成功记录，避免 UnexpectedRollbackException")
    void testSyncConnectorRollbackIsolationOnPartialFailure() {
        // mock://partial-his-view 会返回一条合法记录和一条 encounterNo 为 null 的违规记录（触发数据库非空约束）
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-PARTIAL-FAIL-CONN",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "mock://partial-his-view"
        );
        DataSourceConnectorResponse conn = connectorSyncService.createConnector(req);

        // 执行同步，验证不会抛出 UnexpectedRollbackException 且能成功记录 PARTIAL 状态批次台账
        DataIngestionBatchResponse batch = connectorSyncService.syncConnector(conn.id());
        assertThat(batch).isNotNull();
        assertThat(batch.status()).isEqualTo(DataIngestionBatch.STATUS_PARTIAL);
        assertThat(batch.autoCommitted()).isEqualTo(1);
        assertThat(batch.failedRecords()).isEqualTo(1);
        assertThat(batch.totalRecords()).isEqualTo(2);

        // 验证连接器状态仍保持 IDLE，且累计处理数递增
        DataSourceConnector updatedConn = connectorRepository.findById(conn.id()).orElseThrow();
        assertThat(updatedConn.getStatus()).isEqualTo(DataSourceConnector.STATUS_IDLE);
        assertThat(updatedConn.getTotalIngested()).isEqualTo(1L);

        // qualityScore 必须为触及患者的真实平均质量评分：
        // 成功包仅含就诊+诊断+用药+基线（缺报告与指标），实际均分为 70.0，
        // 而非曾经的 100.0 * 成功率 (1/2 = 50.0) 伪语义
        assertThat(batch.qualityScore()).isEqualTo(70.0);
    }

    @Test
    @DisplayName("事务隔离防冲突测试：全部数据包异常时正确记录 FAILED 批次与连接器 ERROR 状态，避免事务静默回滚")
    void testSyncConnectorRollbackIsolationOnCompleteFailure() {
        // mock://failing-his-view 返回全部违规数据包
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-COMPLETE-FAIL-CONN",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "mock://failing-his-view"
        );
        DataSourceConnectorResponse conn = connectorSyncService.createConnector(req);

        DataIngestionBatchResponse batch = connectorSyncService.syncConnector(conn.id());
        assertThat(batch).isNotNull();
        assertThat(batch.status()).isEqualTo(DataIngestionBatch.STATUS_FAILED);
        assertThat(batch.autoCommitted()).isEqualTo(0);
        assertThat(batch.failedRecords()).isEqualTo(1);

        DataSourceConnector updatedConn = connectorRepository.findById(conn.id()).orElseThrow();
        assertThat(updatedConn.getStatus()).isEqualTo(DataSourceConnector.STATUS_ERROR);
        assertThat(updatedConn.getTotalIngested()).isEqualTo(0L);
    }

    @Test
    @DisplayName("SqlSafetyValidator：字符串字面量中的 DML 关键字不误报，PostgreSQL 滥用函数与多语句仍被拒绝")
    void testSqlSafetyValidatorLiteralsAndPostgresAbuseFunctions() {
        // 1. 字面量中的 'DROP TABLE x' 属于业务文本，合法 SELECT 必须被接受
        org.assertj.core.api.Assertions.assertThatCode(() ->
                SqlSafetyValidator.validateReadOnlySql("SELECT * FROM v_patient WHERE note = 'DROP TABLE x'")
        ).doesNotThrowAnyException();

        // 2. pg_sleep 必须被拒绝
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT pg_sleep(10)"));

        // 3. dblink_exec 必须被拒绝
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT dblink_exec('host','DROP TABLE t')"));

        // 4. 多语句注入仍必须被拒绝
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT 1; DROP TABLE t"));

        // 5. 其余 PostgreSQL 滥用函数必须被拒绝
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT pg_read_file('/etc/passwd')"));
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT lo_export()"));
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT pg_ls_dir('/')"));
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT pg_terminate_backend(123)"));

        // 6. 注释剥离后仍保留块注释定界符视为注释篡改，必须被拒绝
        assertThrows(IllegalArgumentException.class, () ->
                SqlSafetyValidator.validateReadOnlySql("SELECT /* DROP TABLE t */ * FROM v_patient"));

        // 7. 通过连接器创建入口同样拒绝 PostgreSQL 滥用函数
        CreateConnectorRequest pgSleepReq = new CreateConnectorRequest(
                "TEST-HIS-PGSLEEP",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "jdbc:postgresql://localhost:5432/his_db",
                "{\"sql\": \"SELECT pg_sleep(10)\"}",
                "0 */30 * * * *",
                "updated_at",
                null,
                Boolean.TRUE
        );
        assertThrows(IllegalArgumentException.class, () -> connectorSyncService.createConnector(pgSleepReq));
    }

    @Test
    @DisplayName("自动建档占位患者人口学信息基于 pseudoId 确定性派生，不同 pseudoId 互不碰撞且标记待核实身份")
    void testPlaceholderPatientDeterministicDistinctDemographics() {
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-PLACEHOLDER-CONN",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "mock://his-view"
        );
        DataSourceConnectorResponse conn = connectorSyncService.createConnector(req);
        connectorSyncService.syncConnector(conn.id());

        PatientProfile p001 = profileRepository.findByPatientNo("P-MOCK-HIS-001").orElseThrow();
        PatientProfile p002 = profileRepository.findByPatientNo("P-MOCK-HIS-002").orElseThrow();

        // 名称为待核实占位格式
        assertThat(p001.getName()).startsWith("待核实患者-");
        assertThat(p002.getName()).startsWith("待核实患者-");

        // baselineJson 标记身份待核实
        assertThat(p001.getBaselineJson()).contains("PENDING_VERIFICATION");
        assertThat(p002.getBaselineJson()).contains("PENDING_VERIFICATION");

        // 不同 pseudoId 必须派生出互不相同的占位人口学信息（确定性哈希不碰撞）
        boolean demographicsDiffer =
                !p001.getGender().equals(p002.getGender())
                        || !p001.getBirthDate().equals(p002.getBirthDate())
                        || !p001.getPhoneMasked().equals(p002.getPhoneMasked());
        assertThat(demographicsDiffer).as(
                "两个不同 pseudoId 的占位患者 demographics 不应完全相同: g1=%s/g2=%s, b1=%s/b2=%s, ph1=%s/ph2=%s",
                p001.getGender(), p002.getGender(),
                p001.getBirthDate(), p002.getBirthDate(),
                p001.getPhoneMasked(), p002.getPhoneMasked()).isTrue();
    }

    @Test
    @DisplayName("批次 qualityScore 记录触及患者的真实平均数据质量评分而非成功率，且兼容 JDBC 空格水位线推进")
    void testBatchQualityScoreUsesMeanPatientQuality() {
        CreateConnectorRequest req = new CreateConnectorRequest(
                "TEST-QUALITY-CONN",
                DataSourceConnector.TYPE_HIS_DB_VIEW,
                "mock://his-view"
        );
        DataSourceConnectorResponse conn = connectorSyncService.createConnector(req);

        DataIngestionBatchResponse batch = connectorSyncService.syncConnector(conn.id());
        assertThat(batch).isNotNull();
        assertThat(batch.status()).isEqualTo(DataIngestionBatch.STATUS_COMPLETED);
        assertThat(batch.autoCommitted()).isGreaterThan(0);

        // mock 数据包包含完整六域临床数据，触及患者真实平均质量评分应为满分 100（而非成功率伪装值）
        assertThat(batch.qualityScore()).isEqualTo(100.0);

        // 验证水位线以 ISO 格式（T 分隔）回写
        DataSourceConnector updatedConn = connectorRepository.findById(conn.id()).orElseThrow();
        assertThat(updatedConn.getWatermarkValue()).contains("T");

        // 以 JDBC 风格空格时间戳作为存量水位线，验证能被正确解析并推进
        updatedConn.setWatermarkValue("2026-11-20 09:30:00.0");
        connectorRepository.save(updatedConn);

        DataIngestionBatchResponse batch2 = connectorSyncService.syncConnector(conn.id());
        assertThat(batch2).isNotNull();

        DataSourceConnector advancedConn = connectorRepository.findById(conn.id()).orElseThrow();
        assertThat(advancedConn.getWatermarkValue()).isNotNull();
        java.time.LocalDateTime advanced = java.time.LocalDateTime.parse(advancedConn.getWatermarkValue());
        assertThat(advanced).isAfter(java.time.LocalDateTime.parse("2026-11-20T09:30:00"));
    }
}
