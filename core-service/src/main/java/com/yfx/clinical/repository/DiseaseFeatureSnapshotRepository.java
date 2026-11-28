package com.yfx.clinical.repository;

import com.yfx.clinical.entity.DiseaseFeatureSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 专病特征快照数据访问仓库。
 */
public interface DiseaseFeatureSnapshotRepository extends JpaRepository<DiseaseFeatureSnapshot, Long> {

    /**
     * 根据患者 ID、专病 ID 和时间窗口天数查询快照。
     *
     * @param patientId 患者 ID
     * @param diseaseId 专病模板 ID
     * @param windowDays 滑动窗口天数
     * @return 匹配的特征快照 Optional 包装
     */
    Optional<DiseaseFeatureSnapshot> findByPatientIdAndDiseaseIdAndWindowDays(
            Long patientId, Long diseaseId, Integer windowDays);

    /**
     * 根据患者 ID 查询所有专病特征快照。
     *
     * @param patientId 患者 ID
     * @return 该患者的所有特征快照列表
     */
    List<DiseaseFeatureSnapshot> findByPatientId(Long patientId);
}
