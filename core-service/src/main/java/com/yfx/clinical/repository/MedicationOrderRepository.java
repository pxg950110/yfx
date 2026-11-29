package com.yfx.clinical.repository;

import com.yfx.clinical.entity.MedicationOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * 用药医嘱记录数据访问仓库。
 */
public interface MedicationOrderRepository extends JpaRepository<MedicationOrder, Long> {

    /**
     * 根据患者 ID 查询所有用药医嘱，按起始时间倒序排列。
     *
     * @param patientId 患者 ID
     * @return 医嘱记录列表
     */
    List<MedicationOrder> findByPatientIdOrderByStartDateDesc(Long patientId);

    /**
     * 统计指定患者的用药医嘱数量。
     *
     * @param patientId 患者 ID
     * @return 医嘱记录总数
     */
    long countByPatientId(Long patientId);

    /**
     * 按患者 ID 分组统计用药医嘱记录数量。
     *
     * @return [patientId, count] 数组列表
     */
    @Query("SELECT m.patientId, count(m) FROM MedicationOrder m GROUP BY m.patientId")
    List<Object[]> countGroupByPatientId();
}
