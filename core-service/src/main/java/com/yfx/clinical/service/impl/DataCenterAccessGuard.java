package com.yfx.clinical.service.impl;

import com.yfx.clinical.entity.InternalAccessAudit;
import com.yfx.clinical.repository.InternalAccessAuditRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * 数据中心访问安全门卫组件。
 * 统一执行 /datacenter/** 端点的 DOCTOR/SYSTEM 角色校验（复制 internal 网关 verifyDoctorOrSystemRole 语义）
 * 并将每次访问写入 internal_access_audit 审计日志表，保证数据中心全端点 fail-closed。
 */
@Component
public class DataCenterAccessGuard {

    private static final String ROLE_DOCTOR = "DOCTOR";
    private static final String ROLE_SYSTEM = "SYSTEM";
    private static final String UNKNOWN_ACTOR = "UNKNOWN";

    private final InternalAccessAuditRepository auditRepository;

    /**
     * 构造函数，注入访问审计日志仓储。
     *
     * @param auditRepository 访问审计日志仓储
     */
    public DataCenterAccessGuard(InternalAccessAuditRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    /**
     * 校验访问者角色是否允许访问数据中心端点（仅允许 DOCTOR 或 SYSTEM）。
     * 缺失角色、PATIENT、RESEARCHER 等其他角色一律拒绝并抛出 403。
     *
     * @param role 访问者角色（来自 X-Actor-Role 请求头）
     */
    public void verifyDoctorOrSystemRole(String role) {
        if (role == null || role.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing actor role for datacenter access");
        }
        if (!ROLE_DOCTOR.equals(role) && !ROLE_SYSTEM.equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only DOCTOR or SYSTEM role allowed for datacenter endpoints");
        }
    }

    /**
     * 将一次数据中心访问写入 internal_access_audit 审计日志表。
     *
     * @param role 访问者角色
     * @param actorId 访问者唯一标识（缺失时以 UNKNOWN 记录）
     * @param endpoint 访问端点路径
     * @param targetPatientId 目标患者主键 ID（无患者上下文时为 null）
     */
    public void audit(String role, String actorId, String endpoint, Long targetPatientId) {
        String resolvedActorId = (actorId == null || actorId.isBlank()) ? UNKNOWN_ACTOR : actorId;
        auditRepository.save(new InternalAccessAudit(role, resolvedActorId, endpoint, targetPatientId));
    }
}
