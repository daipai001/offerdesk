package com.offerdesk.module.user.career.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 职业方向推荐的评分参数。
 *
 * <p>默认值保持原有口径；运营调权重时只改配置，不改代码。
 * 方向分类规则仍在 {@code direction_rules} / {@code data/direction-rules.json}，
 * 这里只负责“同一批方向之间的排序权重”。</p>
 */
@Component
@ConfigurationProperties(prefix = "offerdesk.career")
public class CareerRuleProperties {

    /** 总分权重：能力覆盖 / 偏好 / 行为。 */
    private double capabilityWeight = 0.65;
    private double preferenceWeight = 0.20;
    private double behaviorWeight = 0.15;

    /** 用户反馈修正：感兴趣、不感兴趣、已投递。 */
    private double interestedDelta = 0.08;
    private double notInterestedDelta = 0.25;
    private double appliedDelta = 0.08;

    /** 偏好分内部权重：目标岗位族 / 城市 / 薪资 / 职级。 */
    private double preferenceFamilyWeight = 0.5;
    private double preferenceCityWeight = 0.2;
    private double preferenceSalaryWeight = 0.2;
    private double preferenceSeniorityWeight = 0.1;
    /** 薪资差距在多少比例内算“接近”。 */
    private double salaryNearRatio = 0.15;

    /** 能力覆盖内部权重：CORE / IMPORTANT；只有 IMPORTANT 时的折减。 */
    private double coverageCoreWeight = 0.7;
    private double coverageImportantWeight = 0.3;
    private double coverageImportantOnlyFactor = 0.6;
    /** 证据质量对能力分的放大：base + scale * quality。 */
    private double evidenceBase = 0.75;
    private double evidenceScale = 0.25;
    private double defaultEvidenceQuality = 0.25;

    /** 置信度公式：base + perItem*min(items,maxItems) + perApplication*min(apps,maxApps) + observedBonus。 */
    private double confidenceBase = 0.2;
    private double confidencePerItem = 0.05;
    private int confidenceMaxItems = 8;
    private double confidencePerApplication = 0.04;
    private int confidenceMaxApplications = 5;
    private double confidenceObservedBonus = 0.05;
    private double confidenceCap = 0.9;

    @PostConstruct
    void validate() {
        if (capabilityWeight < 0 || preferenceWeight < 0 || behaviorWeight < 0
                || capabilityWeight + preferenceWeight + behaviorWeight <= 0) {
            throw new IllegalStateException("CAREER_*_WEIGHT 必须为非负数且合计大于 0");
        }
        if (preferenceFamilyWeight < 0 || preferenceCityWeight < 0
                || preferenceSalaryWeight < 0 || preferenceSeniorityWeight < 0
                || preferenceFamilyWeight + preferenceCityWeight
                + preferenceSalaryWeight + preferenceSeniorityWeight <= 0) {
            throw new IllegalStateException("CAREER_PREFERENCE_*_WEIGHT 必须为非负数且合计大于 0");
        }
        if (coverageCoreWeight < 0 || coverageImportantWeight < 0
                || coverageCoreWeight + coverageImportantWeight <= 0) {
            throw new IllegalStateException("CAREER_COVERAGE_*_WEIGHT 必须为非负数且合计大于 0");
        }
        if (interestedDelta < 0 || interestedDelta > 1 || notInterestedDelta < 0
                || notInterestedDelta > 1 || appliedDelta < 0 || appliedDelta > 1) {
            throw new IllegalStateException("CAREER_*_DELTA 必须在 0-1 之间");
        }
        if (salaryNearRatio < 0) {
            throw new IllegalStateException("CAREER_SALARY_NEAR_RATIO 不能为负数");
        }
        if (evidenceBase < 0 || evidenceScale < 0 || defaultEvidenceQuality < 0
                || defaultEvidenceQuality > 1) {
            throw new IllegalStateException("CAREER_EVIDENCE_* 参数非法");
        }
        if (confidenceBase < 0 || confidencePerItem < 0 || confidenceMaxItems < 0
                || confidencePerApplication < 0 || confidenceMaxApplications < 0
                || confidenceObservedBonus < 0
                || confidenceCap < 0 || confidenceCap > 1) {
            throw new IllegalStateException("CAREER_CONFIDENCE_* 参数非法");
        }
    }

    public double getCapabilityWeight() {
        return capabilityWeight;
    }

    public void setCapabilityWeight(double capabilityWeight) {
        this.capabilityWeight = capabilityWeight;
    }

    public double getPreferenceWeight() {
        return preferenceWeight;
    }

    public void setPreferenceWeight(double preferenceWeight) {
        this.preferenceWeight = preferenceWeight;
    }

    public double getBehaviorWeight() {
        return behaviorWeight;
    }

    public void setBehaviorWeight(double behaviorWeight) {
        this.behaviorWeight = behaviorWeight;
    }

    public double getInterestedDelta() {
        return interestedDelta;
    }

    public void setInterestedDelta(double interestedDelta) {
        this.interestedDelta = interestedDelta;
    }

    public double getNotInterestedDelta() {
        return notInterestedDelta;
    }

    public void setNotInterestedDelta(double notInterestedDelta) {
        this.notInterestedDelta = notInterestedDelta;
    }

    public double getAppliedDelta() {
        return appliedDelta;
    }

    public void setAppliedDelta(double appliedDelta) {
        this.appliedDelta = appliedDelta;
    }

    public double getPreferenceFamilyWeight() {
        return preferenceFamilyWeight;
    }

    public void setPreferenceFamilyWeight(double preferenceFamilyWeight) {
        this.preferenceFamilyWeight = preferenceFamilyWeight;
    }

    public double getPreferenceCityWeight() {
        return preferenceCityWeight;
    }

    public void setPreferenceCityWeight(double preferenceCityWeight) {
        this.preferenceCityWeight = preferenceCityWeight;
    }

    public double getPreferenceSalaryWeight() {
        return preferenceSalaryWeight;
    }

    public void setPreferenceSalaryWeight(double preferenceSalaryWeight) {
        this.preferenceSalaryWeight = preferenceSalaryWeight;
    }

    public double getPreferenceSeniorityWeight() {
        return preferenceSeniorityWeight;
    }

    public void setPreferenceSeniorityWeight(double preferenceSeniorityWeight) {
        this.preferenceSeniorityWeight = preferenceSeniorityWeight;
    }

    public double getSalaryNearRatio() {
        return salaryNearRatio;
    }

    public void setSalaryNearRatio(double salaryNearRatio) {
        this.salaryNearRatio = salaryNearRatio;
    }

    public double getCoverageCoreWeight() {
        return coverageCoreWeight;
    }

    public void setCoverageCoreWeight(double coverageCoreWeight) {
        this.coverageCoreWeight = coverageCoreWeight;
    }

    public double getCoverageImportantWeight() {
        return coverageImportantWeight;
    }

    public void setCoverageImportantWeight(double coverageImportantWeight) {
        this.coverageImportantWeight = coverageImportantWeight;
    }

    public double getCoverageImportantOnlyFactor() {
        return coverageImportantOnlyFactor;
    }

    public void setCoverageImportantOnlyFactor(double coverageImportantOnlyFactor) {
        this.coverageImportantOnlyFactor = coverageImportantOnlyFactor;
    }

    public double getEvidenceBase() {
        return evidenceBase;
    }

    public void setEvidenceBase(double evidenceBase) {
        this.evidenceBase = evidenceBase;
    }

    public double getEvidenceScale() {
        return evidenceScale;
    }

    public void setEvidenceScale(double evidenceScale) {
        this.evidenceScale = evidenceScale;
    }

    public double getDefaultEvidenceQuality() {
        return defaultEvidenceQuality;
    }

    public void setDefaultEvidenceQuality(double defaultEvidenceQuality) {
        this.defaultEvidenceQuality = defaultEvidenceQuality;
    }

    public double getConfidenceBase() {
        return confidenceBase;
    }

    public void setConfidenceBase(double confidenceBase) {
        this.confidenceBase = confidenceBase;
    }

    public double getConfidencePerItem() {
        return confidencePerItem;
    }

    public void setConfidencePerItem(double confidencePerItem) {
        this.confidencePerItem = confidencePerItem;
    }

    public int getConfidenceMaxItems() {
        return confidenceMaxItems;
    }

    public void setConfidenceMaxItems(int confidenceMaxItems) {
        this.confidenceMaxItems = confidenceMaxItems;
    }

    public double getConfidencePerApplication() {
        return confidencePerApplication;
    }

    public void setConfidencePerApplication(double confidencePerApplication) {
        this.confidencePerApplication = confidencePerApplication;
    }

    public int getConfidenceMaxApplications() {
        return confidenceMaxApplications;
    }

    public void setConfidenceMaxApplications(int confidenceMaxApplications) {
        this.confidenceMaxApplications = confidenceMaxApplications;
    }

    public double getConfidenceObservedBonus() {
        return confidenceObservedBonus;
    }

    public void setConfidenceObservedBonus(double confidenceObservedBonus) {
        this.confidenceObservedBonus = confidenceObservedBonus;
    }

    public double getConfidenceCap() {
        return confidenceCap;
    }

    public void setConfidenceCap(double confidenceCap) {
        this.confidenceCap = confidenceCap;
    }
}
