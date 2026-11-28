package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 专病知识模板实体。
 */
@Entity
@Table(name = "disease_template", schema = "clinical")
public class DiseaseTemplate {

    /**
     * 模板生命周期状态：已启用。
     */
    public static final String STATUS_ACTIVE = "ACTIVE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String version;

    @Column(name = "skill_key", nullable = false)
    private String skillKey;

    @Column(name = "screening_rules_json", nullable = false)
    private String screeningRulesJson;

    @Column(nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认构造方法。
     */
    public DiseaseTemplate() {
    }

    /**
     * 获取模板主键 ID。
     *
     * @return 模板 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置模板主键 ID。
     *
     * @param id 模板 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取疾病唯一编码。
     *
     * @return 疾病编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 设置疾病唯一编码。
     *
     * @param code 疾病编码
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * 获取疾病名称。
     *
     * @return 疾病名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设置疾病名称。
     *
     * @param name 疾病名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取模板版本号。
     *
     * @return 模板版本号
     */
    public String getVersion() {
        return version;
    }

    /**
     * 设置模板版本号。
     *
     * @param version 模板版本号
     */
    public void setVersion(String version) {
        this.version = version;
    }

    /**
     * 获取智能体路由键。
     *
     * @return 智能体路由键
     */
    public String getSkillKey() {
        return skillKey;
    }

    /**
     * 设置智能体路由键。
     *
     * @param skillKey 智能体路由键
     */
    public void setSkillKey(String skillKey) {
        this.skillKey = skillKey;
    }

    /**
     * 获取筛查规则定义 JSON。
     *
     * @return 筛查规则 JSON
     */
    public String getScreeningRulesJson() {
        return screeningRulesJson;
    }

    /**
     * 设置筛查规则定义 JSON。
     *
     * @param screeningRulesJson 筛查规则 JSON
     */
    public void setScreeningRulesJson(String screeningRulesJson) {
        this.screeningRulesJson = screeningRulesJson;
    }

    /**
     * 获取模板状态。
     *
     * @return 状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置模板状态。
     *
     * @param status 状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
