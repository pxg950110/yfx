package com.yfx.clinical.repository;

import com.yfx.clinical.entity.RawClinicalEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 原始临床事件数据访问仓库。
 */
public interface RawClinicalEventRepository extends JpaRepository<RawClinicalEvent, Long> {

    /**
     * 根据数据源系统与外部事件唯一标识查询原始事件。
     *
     * @param sourceSystem 数据源系统
     * @param externalEventId 外部事件标识
     * @return 原始事件 Optional 包装
     */
    Optional<RawClinicalEvent> findBySourceSystemAndExternalEventId(String sourceSystem, String externalEventId);

    /**
     * 根据事件处理状态查询原始事件列表。
     *
     * @param processStatus 处理状态（RECEIVED / PROCESSED / NEEDS_REVIEW）
     * @return 匹配状态的原始事件列表
     */
    List<RawClinicalEvent> findByProcessStatus(String processStatus);
}
