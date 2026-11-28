package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床科研入组受试者实体。
 */
@Entity
@Table(name = "research_subject", schema = "clinical")
public class ResearchSubject {

    /**
     * 默认分组试验臂：未分配。
     */
    public static final String DEFAULT_GROUP_ARM = "UNASSIGNED";

    /**
     * 默认入选状态：已纳入。
     */
    public static final String STATUS_INCLUDED = "INCLUDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "subject_code", nullable = false)
    private String subjectCode;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "group_arm", nullable = false)
    private String groupArm = DEFAULT_GROUP_ARM;

    @Column(name = "inclusion_status", nullable = false)
    private String inclusionStatus = STATUS_INCLUDED;

    @Column(name = "enrolled_at", nullable = false)
    private LocalDateTime enrolledAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public ResearchSubject() {
    }

    /**
     * 获取受试者主键 ID。
     *
     * @return 受试者 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置受试者主键 ID。
     *
     * @param id 受试者 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联科研项目 ID。
     *
     * @return 项目 ID
     */
    public Long getProjectId() {
        return projectId;
    }

    /**
     * 设置关联科研项目 ID。
     *
     * @param projectId 项目 ID
     */
    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /**
     * 获取受试者科研脱敏编号（如 SUBJ-0001）。
     *
     * @return 受试者脱敏编号
     */
    public String getSubjectCode() {
        return subjectCode;
    }

    /**
     * 设置受试者科研脱敏编号。
     *
     * @param subjectCode 受试者脱敏编号
     */
    public void setSubjectCode(String subjectCode) {
        this.subjectCode = subjectCode;
    }

    /**
     * 获取关联院内患者主键 ID。
     *
     * @return 患者 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置关联院内患者主键 ID。
     *
     * @param patientId 患者 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取受试者试验分组臂（Group Arm）。
     *
     * @return 试验分组臂
     */
    public String getGroupArm() {
        return groupArm;
    }

    /**
     * 设置受试者试验分组臂。
     *
     * @param groupArm 试验分组臂
     */
    public void setGroupArm(String groupArm) {
        this.groupArm = groupArm;
    }

    /**
     * 获取受试者入选状态。
     *
     * @return 入选状态
     */
    public String getInclusionStatus() {
        return inclusionStatus;
    }

    /**
     * 设置受试者入选状态。
     *
     * @param inclusionStatus 入选状态
     */
    public void setInclusionStatus(String inclusionStatus) {
        this.inclusionStatus = inclusionStatus;
    }

    /**
     * 获取受试者入组时间。
     *
     * @return 入组时间
     */
    public LocalDateTime getEnrolledAt() {
        return enrolledAt;
    }

    /**
     * 设置受试者入组时间。
     *
     * @param enrolledAt 入组时间
     */
    public void setEnrolledAt(LocalDateTime enrolledAt) {
        this.enrolledAt = enrolledAt;
    }
}
