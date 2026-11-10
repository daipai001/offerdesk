package com.offerdesk.module.user.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 微信订阅消息配置。模板字段名由微信后台模板决定，可通过配置覆盖。
 */
@Component
@ConfigurationProperties(prefix = "offerdesk.wechat.subscribe")
public class WeChatSubscribeProperties {

    /** 是否真正调用微信发送接口；开发环境可保持关闭。 */
    private boolean enabled = false;
    /** 订阅消息模板 ID，必须在小程序后台申请。 */
    private String templateId = "";
    /** 点击消息进入的小程序页面。 */
    private String page = "pages/today/index";
    /** developer / trial / formal。 */
    private String miniprogramState = "developer";
    /** 模板中的任务标题字段，例如 thing1。 */
    private String titleKey = "thing1";
    /** 模板中的时间字段，例如 time2。 */
    private String timeKey = "time2";
    /** 模板中的备注字段，例如 thing3。 */
    private String remarkKey = "thing3";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getTemplateId() {
        return templateId;
    }

    public void setTemplateId(String templateId) {
        this.templateId = templateId;
    }

    public String getPage() {
        return page;
    }

    public void setPage(String page) {
        this.page = page;
    }

    public String getMiniprogramState() {
        return miniprogramState;
    }

    public void setMiniprogramState(String miniprogramState) {
        this.miniprogramState = miniprogramState;
    }

    public String getTitleKey() {
        return titleKey;
    }

    public void setTitleKey(String titleKey) {
        this.titleKey = titleKey;
    }

    public String getTimeKey() {
        return timeKey;
    }

    public void setTimeKey(String timeKey) {
        this.timeKey = timeKey;
    }

    public String getRemarkKey() {
        return remarkKey;
    }

    public void setRemarkKey(String remarkKey) {
        this.remarkKey = remarkKey;
    }
}
