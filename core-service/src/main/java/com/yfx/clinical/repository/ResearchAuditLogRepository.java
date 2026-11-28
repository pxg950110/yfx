package com.yfx.clinical.repository;

import com.yfx.clinical.entity.ResearchAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 临床科研操作合规审计日志仓库。
 */
public interface ResearchAuditLogRepository extends JpaRepository<ResearchAuditLog, Long> {

    /**
     * 根据科研项目 ID 查询该项目产生的所有审计日志。
     *
     * @param projectId 科研项目 ID
     * @return 审计日志列表
     */
    List<ResearchAuditLog> findByProjectId(Long projectId);
}
