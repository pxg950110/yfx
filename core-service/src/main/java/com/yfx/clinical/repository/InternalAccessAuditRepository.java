package com.yfx.clinical.repository;

import com.yfx.clinical.entity.InternalAccessAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 内部脱敏服务访问审计日志数据访问仓库。
 */
public interface InternalAccessAuditRepository extends JpaRepository<InternalAccessAudit, Long> {

    /**
     * 根据访问者标识查询访问审计日志列表。
     *
     * @param actorId 访问者唯一标识
     * @return 匹配的审计日志列表
     */
    List<InternalAccessAudit> findByActorId(String actorId);

    /**
     * 根据目标患者 ID 查询访问审计日志列表。
     *
     * @param targetPatientId 目标患者主键 ID
     * @return 匹配的审计日志列表
     */
    List<InternalAccessAudit> findByTargetPatientId(Long targetPatientId);
}
