package com.offerdesk.module.user.match.config;

import jakarta.annotation.PostConstruct;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 匹配评分参数。默认值保持原有口径；可通过环境变量调整，避免改代码。
 *
 * <p>评分公式：raw = 覆盖度 × coverageWeight + 门槛分 × gateWeight；
 * 门槛分 = 硬门槛 × hardGateWeight% + 偏好 × (100 - hardGateWeight)%。</p>
 */
@Component
@ConfigurationProperties(prefix = "offerdesk.match")
public class MatchRuleProperties {

    /** 写入报告 engine_version，变更规则时递增。 */
    private String version = "match-capability-v2";
    private int coverageWeight = 70;
    private int gateWeight = 30;
    private int hardGateWeight = 75;
    private double metThreshold = 0.6;
    private double partialFactor = 0.5;
    private double gateNearFactor = 0.5;
    private int gateFailCap = 60;
    private int gateNearCap = 75;
    private int softWeight = 1;
    /** 薪资门槛容差：固定下限（K）与按岗位上限比例取较大值。 */
    private double salaryToleranceMinK = 3;
    private double salaryToleranceRatio = 0.15;
    /** 经验差不超过该年限时判 NEAR，而不是 FAIL。 */
    private double experienceNearYears = 1;
    /** 画像未填目标岗位族时，投递次数达到该值才用行为偏好补位。 */
    private int behaviorPreferenceMinApplications = 10;
    /** 学历要求识别词；可由 MATCH_EDUCATION_WORDS 覆盖。 */
    private List<String> educationWords = List.of(
            "学历", "本科", "硕士", "博士", "大专", "专科", "统招", "985", "211",
            "bachelor", "master's", "masters", "master degree", "phd", "doctorate",
            "doctoral", "associate degree", "undergraduate");
    /** 语言要求识别词；可由 MATCH_LANGUAGE_WORDS 覆盖。 */
    private List<String> languageWords = List.of(
            "英语", "英文", "四级", "六级", "cet", "雅思", "托福", "双语",
            "english", "toefl", "ielts", "bilingual");

    @PostConstruct
    void validate() {
        if (version == null || version.isBlank()) {
            throw new IllegalStateException("MATCH_RULE_VERSION 不能为空");
        }
        if (coverageWeight < 0 || gateWeight < 0 || coverageWeight + gateWeight <= 0) {
            throw new IllegalStateException("MATCH_COVERAGE_WEIGHT / MATCH_GATE_WEIGHT 必须为非负数且合计大于 0");
        }
        if (hardGateWeight < 0 || hardGateWeight > 100) {
            throw new IllegalStateException("MATCH_HARD_GATE_WEIGHT 必须在 0-100 之间");
        }
        if (metThreshold < 0 || metThreshold > 1) {
            throw new IllegalStateException("MATCH_MET_THRESHOLD 必须在 0-1 之间");
        }
        if (partialFactor < 0 || partialFactor > 1 || gateNearFactor < 0 || gateNearFactor > 1) {
            throw new IllegalStateException("MATCH_PARTIAL_FACTOR / MATCH_GATE_NEAR_FACTOR 必须在 0-1 之间");
        }
        if (gateFailCap < 0 || gateFailCap > 100 || gateNearCap < 0 || gateNearCap > 100) {
            throw new IllegalStateException("MATCH_GATE_FAIL_CAP / MATCH_GATE_NEAR_CAP 必须在 0-100 之间");
        }
        if (softWeight < 0) {
            throw new IllegalStateException("MATCH_SOFT_WEIGHT 不能为负数");
        }
        if (salaryToleranceMinK < 0 || salaryToleranceRatio < 0) {
            throw new IllegalStateException("MATCH_SALARY_TOLERANCE_* 不能为负数");
        }
        if (experienceNearYears < 0) {
            throw new IllegalStateException("MATCH_EXPERIENCE_NEAR_YEARS 不能为负数");
        }
        if (behaviorPreferenceMinApplications < 0) {
            throw new IllegalStateException("MATCH_BEHAVIOR_MIN_APPLICATIONS 不能为负数");
        }
        if (educationWords == null || educationWords.isEmpty()) {
            throw new IllegalStateException("MATCH_EDUCATION_WORDS 不能为空");
        }
        if (languageWords == null || languageWords.isEmpty()) {
            throw new IllegalStateException("MATCH_LANGUAGE_WORDS 不能为空");
        }
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public int getCoverageWeight() {
        return coverageWeight;
    }

    public void setCoverageWeight(int coverageWeight) {
        this.coverageWeight = coverageWeight;
    }

    public int getGateWeight() {
        return gateWeight;
    }

    public void setGateWeight(int gateWeight) {
        this.gateWeight = gateWeight;
    }

    public int getHardGateWeight() {
        return hardGateWeight;
    }

    public void setHardGateWeight(int hardGateWeight) {
        this.hardGateWeight = hardGateWeight;
    }

    public double getMetThreshold() {
        return metThreshold;
    }

    public void setMetThreshold(double metThreshold) {
        this.metThreshold = metThreshold;
    }

    public double getPartialFactor() {
        return partialFactor;
    }

    public void setPartialFactor(double partialFactor) {
        this.partialFactor = partialFactor;
    }

    public double getGateNearFactor() {
        return gateNearFactor;
    }

    public void setGateNearFactor(double gateNearFactor) {
        this.gateNearFactor = gateNearFactor;
    }

    public int getGateFailCap() {
        return gateFailCap;
    }

    public void setGateFailCap(int gateFailCap) {
        this.gateFailCap = gateFailCap;
    }

    public int getGateNearCap() {
        return gateNearCap;
    }

    public void setGateNearCap(int gateNearCap) {
        this.gateNearCap = gateNearCap;
    }

    public int getSoftWeight() {
        return softWeight;
    }

    public void setSoftWeight(int softWeight) {
        this.softWeight = softWeight;
    }

    public double getSalaryToleranceMinK() {
        return salaryToleranceMinK;
    }

    public void setSalaryToleranceMinK(double salaryToleranceMinK) {
        this.salaryToleranceMinK = salaryToleranceMinK;
    }

    public double getSalaryToleranceRatio() {
        return salaryToleranceRatio;
    }

    public void setSalaryToleranceRatio(double salaryToleranceRatio) {
        this.salaryToleranceRatio = salaryToleranceRatio;
    }

    public double getExperienceNearYears() {
        return experienceNearYears;
    }

    public void setExperienceNearYears(double experienceNearYears) {
        this.experienceNearYears = experienceNearYears;
    }

    public int getBehaviorPreferenceMinApplications() {
        return behaviorPreferenceMinApplications;
    }

    public void setBehaviorPreferenceMinApplications(int behaviorPreferenceMinApplications) {
        this.behaviorPreferenceMinApplications = behaviorPreferenceMinApplications;
    }

    public List<String> getEducationWords() {
        return educationWords;
    }

    public void setEducationWords(List<String> educationWords) {
        this.educationWords = educationWords;
    }

    public List<String> getLanguageWords() {
        return languageWords;
    }

    public void setLanguageWords(List<String> languageWords) {
        this.languageWords = languageWords;
    }
}
