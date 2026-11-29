package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

/**
 * 用药医嘱与处方记录实体，映射 clinical.medication_order 表。
 * 记录患者的商品名、标准通用名、剂量、频次、给药途径及起止周期。
 */
@Entity
@Table(name = "medication_order", schema = "clinical")
public class MedicationOrder {

    /**
     * 默认给药途径：口服。
     */
    public static final String DEFAULT_ROUTE = "口服";

    /**
     * 医嘱激活/执行中状态。
     */
    public static final String STATUS_ACTIVE = "ACTIVE";

    /**
     * 医嘱停止/停药状态。
     */
    public static final String STATUS_STOPPED = "STOPPED";

    /**
     * AI 结构化抽取状态。
     */
    public static final String STATUS_AI_EXTRACTED = "AI_EXTRACTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "encounter_id")
    private Long encounterId;

    @Column(name = "drug_name", nullable = false, length = 128)
    private String drugName;

    @Column(name = "generic_name", nullable = false, length = 128)
    private String genericName;

    @Column(name = "dosage", nullable = false, length = 64)
    private String dosage;

    @Column(name = "frequency", nullable = false, length = 64)
    private String frequency;

    @Column(name = "route", nullable = false, length = 32)
    private String route = DEFAULT_ROUTE;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "status", nullable = false, length = 32)
    private String status = STATUS_ACTIVE;

    @Column(name = "raw_event_id")
    private Long rawEventId;

    /**
     * 默认无参构造函数。
     */
    public MedicationOrder() {
    }

    /**
     * 获取用药医嘱 ID。
     *
     * @return 医嘱 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置用药医嘱 ID。
     *
     * @param id 医嘱 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取患者主键 ID。
     *
     * @return 患者 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置患者主键 ID。
     *
     * @param patientId 患者 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取关联的就诊记录 ID。
     *
     * @return 就诊记录 ID
     */
    public Long getEncounterId() {
        return encounterId;
    }

    /**
     * 设置关联的就诊记录 ID。
     *
     * @param encounterId 就诊记录 ID
     */
    public void setEncounterId(Long encounterId) {
        this.encounterId = encounterId;
    }

    /**
     * 获取药品商品名。
     *
     * @return 药品商品名
     */
    public String getDrugName() {
        return drugName;
    }

    /**
     * 设置药品商品名。
     *
     * @param drugName 药品商品名
     */
    public void setDrugName(String drugName) {
        this.drugName = drugName;
    }

    /**
     * 获取药品标准通用名。
     *
     * @return 药品通用名
     */
    public String getGenericName() {
        return genericName;
    }

    /**
     * 设置药品标准通用名。
     *
     * @param genericName 药品通用名
     */
    public void setGenericName(String genericName) {
        this.genericName = genericName;
    }

    /**
     * 获取单次给药剂量规格。
     *
     * @return 剂量
     */
    public String getDosage() {
        return dosage;
    }

    /**
     * 设置单次给药剂量规格。
     *
     * @param dosage 剂量
     */
    public void setDosage(String dosage) {
        this.dosage = dosage;
    }

    /**
     * 获取用药频次（如 Qd、Bid、Tid）。
     *
     * @return 频次
     */
    public String getFrequency() {
        return frequency;
    }

    /**
     * 设置用药频次。
     *
     * @param frequency 频次
     */
    public void setFrequency(String frequency) {
        this.frequency = frequency;
    }

    /**
     * 获取给药途径（如 口服、静脉滴注）。
     *
     * @return 给药途径
     */
    public String getRoute() {
        return route;
    }

    /**
     * 设置给药途径。
     *
     * @param route 给药途径
     */
    public void setRoute(String route) {
        this.route = route;
    }

    /**
     * 获取用药起始日期。
     *
     * @return 起始日期
     */
    public LocalDate getStartDate() {
        return startDate;
    }

    /**
     * 设置用药起始日期。
     *
     * @param startDate 起始日期
     */
    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    /**
     * 获取用药终止/停药日期。
     *
     * @return 终止日期
     */
    public LocalDate getEndDate() {
        return endDate;
    }

    /**
     * 设置用药终止/停药日期。
     *
     * @param endDate 终止日期
     */
    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }

    /**
     * 获取医嘱执行状态（ACTIVE/STOPPED/AI_EXTRACTED）。
     *
     * @return 医嘱状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置医嘱执行状态。
     *
     * @param status 医嘱状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取关联的原始临床事件 ID。
     *
     * @return 原始事件 ID
     */
    public Long getRawEventId() {
        return rawEventId;
    }

    /**
     * 设置关联的原始临床事件 ID。
     *
     * @param rawEventId 原始事件 ID
     */
    public void setRawEventId(Long rawEventId) {
        this.rawEventId = rawEventId;
    }
}
