package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 内部脱敏服务访问审计日志实体。
 */
@Entity
@Table(name = "internal_access_audit", schema = "clinical")
public class InternalAccessAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_role", nullable = false)
    private String actorRole;

    @Column(name = "actor_id", nullable = false)
    private String actorId;

    @Column(nullable = false)
    private String endpoint;

    @Column(name = "target_patient_id")
    private Long targetPatientId;

    @Column(name = "accessed_at", nullable = false)
    private LocalDateTime accessedAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public InternalAccessAudit() {
    }

    /**
     * 全参构造函数。
     *
     * @param actorRole 访问者角色
     * @param actorId 访问者唯一标识
     * @param endpoint 访问端点 URL
     * @param targetPatientId 目标患者主键 ID
     */
    public InternalAccessAudit(String actorRole, String actorId, String endpoint, Long targetPatientId) {
        this.actorRole = actorRole;
        this.actorId = actorId;
        this.endpoint = endpoint;
        this.targetPatientId = targetPatientId;
        this.accessedAt = LocalDateTime.now();
    }

    /**
     * 获取审计日志主键 ID。
     *
     * @return 审计 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置审计日志主键 ID。
     *
     * @param id 审计 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取访问者角色。
     *
     * @return 角色字符串
     */
    public String getActorRole() {
        return actorRole;
    }

    /**
     * 设置访问者角色。
     *
     * @param actorRole 角色字符串
     */
    public void setActorRole(String actorRole) {
        this.actorRole = actorRole;
    }

    /**
     * 获取访问者唯一标识。
     *
     * @return 访问者标识
     */
    public String getActorId() {
        return actorId;
    }

    /**
     * 设置访问者唯一标识。
     *
     * @param actorId 访问者标识
     */
    public void setActorId(String actorId) {
        this.actorId = actorId;
    }

    /**
     * 获取访问端点路径。
     *
     * @return 端点路径
     */
    public String getEndpoint() {
        return endpoint;
    }

    /**
     * 设置访问端点路径。
     *
     * @param endpoint 端点路径
     */
    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    /**
     * 获取目标患者主键 ID。
     *
     * @return 目标患者 ID
     */
    public Long getTargetPatientId() {
        return targetPatientId;
    }

    /**
     * 设置目标患者主键 ID。
     *
     * @param targetPatientId 目标患者 ID
     */
    public void setTargetPatientId(Long targetPatientId) {
        this.targetPatientId = targetPatientId;
    }

    /**
     * 获取访问发生时间。
     *
     * @return 访问时间
     */
    public LocalDateTime getAccessedAt() {
        return accessedAt;
    }

    /**
     * 设置访问发生时间。
     *
     * @param accessedAt 访问时间
     */
    public void setAccessedAt(LocalDateTime accessedAt) {
        this.accessedAt = accessedAt;
    }
}
