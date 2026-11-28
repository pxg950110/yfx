package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床科研操作合规审计日志实体。
 */
@Entity
@Table(name = "research_audit_log", schema = "clinical")
public class ResearchAuditLog {

    /**
     * 默认参数 JSON 占位符。
     */
    public static final String DEFAULT_PARAMS_JSON = "{}";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "actor_id", nullable = false)
    private String actorId;

    @Column(nullable = false)
    private String action;

    @Column(name = "params_json", nullable = false)
    private String paramsJson = DEFAULT_PARAMS_JSON;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public ResearchAuditLog() {
    }

    /**
     * 获取审计日志主键 ID。
     *
     * @return 审计日志 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置审计日志主键 ID。
     *
     * @param id 审计日志 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联科研项目 ID。
     *
     * @return 项目 ID
     */
    public Long getProjectId() {
        return projectId;
    }

    /**
     * 设置关联科研项目 ID。
     *
     * @param projectId 项目 ID
     */
    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /**
     * 获取操作者标识。
     *
     * @return 操作者标识
     */
    public String getActorId() {
        return actorId;
    }

    /**
     * 设置操作者标识。
     *
     * @param actorId 操作者标识
     */
    public void setActorId(String actorId) {
        this.actorId = actorId;
    }

    /**
     * 获取操作行为类型（如 SCREEN, BUILD_CRF, EXPORT）。
     *
     * @return 操作行为
     */
    public String getAction() {
        return action;
    }

    /**
     * 设置操作行为类型。
     *
     * @param action 操作行为
     */
    public void setAction(String action) {
        this.action = action;
    }

    /**
     * 获取操作参数记录 JSON。
     *
     * @return 参数记录 JSON
     */
    public String getParamsJson() {
        return paramsJson;
    }

    /**
     * 设置操作参数记录 JSON。
     *
     * @param paramsJson 参数记录 JSON
     */
    public void setParamsJson(String paramsJson) {
        this.paramsJson = paramsJson;
    }

    /**
     * 获取审计记录产生时间。
     *
     * @return 审计产生时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置审计记录产生时间。
     *
     * @param createdAt 审计产生时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
