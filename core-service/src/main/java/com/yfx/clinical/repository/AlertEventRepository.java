package com.yfx.clinical.repository;

import com.yfx.clinical.entity.AlertEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 临床指标预警事件数据访问仓库。
 */
public interface AlertEventRepository extends JpaRepository<AlertEvent, Long> {

    /**
     * 根据患者 ID 和预警处理状态查询预警列表。
     *
     * @param patientId 患者 ID
     * @param status 预警状态（PENDING / RESOLVED / DISMISSED）
     * @return 匹配的预警事件列表
     */
    List<AlertEvent> findByPatientIdAndStatus(Long patientId, String status);

    /**
     * 根据患者 ID、专病模板 ID 和预警处理状态查询预警列表。
     *
     * @param patientId 患者 ID
     * @param diseaseId 专病模板 ID
     * @param status 预警状态（PENDING / RESOLVED / DISMISSED）
     * @return 匹配的预警事件列表
     */
    List<AlertEvent> findByPatientIdAndDiseaseIdAndStatus(Long patientId, Long diseaseId, String status);

    /**
     * 根据预警处理状态查询所有预警，按创建时间降序排序。
     *
     * @param status 预警状态（PENDING / RESOLVED / DISMISSED）
     * @return 按创建时间倒序排列的预警事件列表
     */
    List<AlertEvent> findByStatusOrderByCreatedAtDesc(String status);
}
