package com.yfx.clinical.service;

import com.yfx.clinical.entity.ResearchCrfRecord;
import com.yfx.clinical.entity.ResearchProject;
import com.yfx.clinical.entity.ResearchSubject;

import java.util.List;
import java.util.Map;

/**
 * 临床科研核心业务服务接口。
 * <p>
 * 提供科研立项合规校验、队列自动化筛选纳管、CRF基线数据对齐与严格去标识化矩阵导出功能。
 * </p>
 */
public interface ResearchService {

    /**
     * 审计操作类型：队列筛查。
     */
    String ACTION_SCREEN = "SCREEN";

    /**
     * 审计操作类型：基线 CRF 对齐构建。
     */
    String ACTION_BUILD_CRF = "BUILD_CRF";

    /**
     * 审计操作类型：科研去标识化数据导出。
     */
    String ACTION_EXPORT = "EXPORT";

    /**
     * 基线访视编码。
     */
    String VISIT_BASELINE = "BASELINE";

    /**
     * 质控状态：自动填报。
     */
    String QC_AUTO_FILLED = "AUTO_FILLED";

    /**
     * 科研受试者脱敏编号格式化模板。
     */
    String SUBJECT_CODE_FORMAT = "SUBJ-%04d";

    /**
     * 默认空 JSON 占位符。
     */
    String DEFAULT_JSON = "{}";

    /**
     * 发起并创建新的临床科研项目。
     *
     * @param title 项目标题
     * @param diseaseCode 关联专病编码
     * @param piDoctorId PI主研医生ID
     * @param irbApprovalNo 伦理审查批件号（必填）
     * @param studyType 研究类型（如 COHORT, RCT 等）
     * @param criteriaJson 入组筛选标准 JSON 字符串
     * @return 已保存的科研项目实体
     * @throws IllegalArgumentException 当伦理审查批件号为空或关联疾病编码不存在时抛出
     */
    ResearchProject createProject(
            String title,
            String diseaseCode,
            String piDoctorId,
            String irbApprovalNo,
            String studyType,
            String criteriaJson
    );

    /**
     * 查询全院所有临床科研项目列表。
     *
     * @return 科研项目实体列表
     */
    List<ResearchProject> listProjects();

    /**
     * 根据科研项目配置的纳排标准执行队列自动化筛选，并将合格患者纳入项目受试者。
     *
     * @param projectId 科研项目 ID
     * @param actorId 操作者医生/研究员 ID（记录合规审计）
     * @return 本次新纳入的受试者列表
     * @throws IllegalArgumentException 当项目不存在时抛出
     */
    List<ResearchSubject> screenCohort(Long projectId, String actorId);

    /**
     * 自动对齐并填报受试者基线 CRF 记录（包含脱敏年龄段、性别及专病基线指标）。
     *
     * @param projectId 科研项目 ID
     * @param actorId 操作者医生/研究员 ID（记录合规审计）
     * @return 对齐更新后的 CRF 记录列表
     */
    List<ResearchCrfRecord> alignBaselineCrf(Long projectId, String actorId);

    /**
     * 导出科研去标识化宽表矩阵（严格剥离姓名、手机号、院内唯一病案号、确切出生日期等 PII 数据）。
     *
     * @param projectId 科研项目 ID
     * @param actorId 操作者医生/研究员 ID（记录合规审计）
     * @return 脱敏后的结构化研究矩阵行列表
     */
    List<Map<String, Object>> exportDeidentifiedMatrix(Long projectId, String actorId);
}
