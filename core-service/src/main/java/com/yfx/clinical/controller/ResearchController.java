package com.yfx.clinical.controller;

import com.yfx.clinical.dto.CreateResearchProjectRequest;
import com.yfx.clinical.dto.ResearchCrfRecordResponse;
import com.yfx.clinical.dto.ResearchProjectResponse;
import com.yfx.clinical.dto.ResearchSubjectResponse;
import com.yfx.clinical.entity.ResearchProject;
import com.yfx.clinical.service.ResearchService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 临床科研管理 REST 控制器。
 * <p>
 * 提供科研项目创建、列表查询、受试者队列筛查、CRF基线数据自动对齐及去标识化宽表数据导出接口。
 * </p>
 */
@RestController
@RequestMapping("/api/clinical/v1/research")
public class ResearchController {

    private final ResearchService researchService;

    /**
     * 构造临床科研控制器。
     *
     * @param researchService 科研业务服务
     */
    public ResearchController(ResearchService researchService) {
        this.researchService = researchService;
    }

    /**
     * 查询全院所有科研项目列表。
     *
     * @return 科研项目响应 DTO 列表
     */
    @GetMapping("/projects")
    public List<ResearchProjectResponse> listProjects() {
        return researchService.listProjects()
                .stream()
                .map(ResearchProjectResponse::from)
                .toList();
    }

    /**
     * 创建新的临床科研项目。
     *
     * @param req 经数据校验的创建项目请求 DTO
     * @return 已创建的科研项目响应 DTO
     */
    @PostMapping("/projects")
    public ResearchProjectResponse createProject(@Valid @RequestBody CreateResearchProjectRequest req) {
        ResearchProject project = researchService.createProject(
                req.title(),
                req.diseaseCode(),
                req.piDoctorId(),
                req.irbApprovalNo(),
                req.studyType(),
                req.criteriaJson()
        );
        return ResearchProjectResponse.from(project);
    }

    /**
     * 对指定科研项目执行队列自动化纳排筛选。
     *
     * @param id 科研项目 ID
     * @param actorId 操作者标识（用于合规审计）
     * @return 脱敏后的受试者响应 DTO 列表
     */
    @PostMapping("/projects/{id}/screen")
    public List<ResearchSubjectResponse> screen(
            @PathVariable Long id,
            @RequestParam String actorId
    ) {
        return researchService.screenCohort(id, actorId)
                .stream()
                .map(ResearchSubjectResponse::from)
                .toList();
    }

    /**
     * 自动对齐构建受试者基线 CRF 记录。
     *
     * @param id 科研项目 ID
     * @param actorId 操作者标识（用于合规审计）
     * @return 基线 CRF 记录响应 DTO 列表
     */
    @PostMapping("/projects/{id}/crf/align-baseline")
    public List<ResearchCrfRecordResponse> alignCrf(
            @PathVariable Long id,
            @RequestParam String actorId
    ) {
        return researchService.alignBaselineCrf(id, actorId)
                .stream()
                .map(ResearchCrfRecordResponse::from)
                .toList();
    }

    /**
     * 导出科研去标识化数据宽表矩阵。
     *
     * @param id 科研项目 ID
     * @param actorId 操作者标识（用于合规审计）
     * @return 去标识化后的数据记录行列表
     */
    @GetMapping("/projects/{id}/export")
    public List<Map<String, Object>> export(
            @PathVariable Long id,
            @RequestParam String actorId
    ) {
        return researchService.exportDeidentifiedMatrix(id, actorId);
    }
}
