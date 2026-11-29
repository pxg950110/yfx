package com.yfx.clinical.repository;

import com.yfx.clinical.entity.MedicationOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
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
     * 检查患者指定原始事件的医嘱记录是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventId(Long patientId, Long rawEventId);

    /**
     * 检查患者指定原始事件及标准通用名的用药医嘱是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @param genericName 药品标准通用名
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventIdAndGenericName(Long patientId, Long rawEventId, String genericName);

    /**
     * 检查患者指定就诊、标准通用名及起始日期的用药医嘱是否存在。
     *
     * @param patientId 患者 ID
     * @param encounterId 就诊 ID
     * @param genericName 药品标准通用名
     * @param startDate 用药起始日期
     * @return 是否存在
     */
    boolean existsByPatientIdAndEncounterIdAndGenericNameAndStartDate(Long patientId, Long encounterId, String genericName, LocalDate startDate);

    /**
     * 检查患者指定标准通用名及起始日期的用药医嘱是否存在。
     *
     * @param patientId 患者 ID
     * @param genericName 药品标准通用名
     * @param startDate 用药起始日期
     * @return 是否存在
     */
    boolean existsByPatientIdAndGenericNameAndStartDate(Long patientId, String genericName, LocalDate startDate);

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
