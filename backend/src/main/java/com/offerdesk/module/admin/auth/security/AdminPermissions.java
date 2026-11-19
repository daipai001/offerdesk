package com.offerdesk.module.admin.auth.security;

/**
 * 管理端权限码常量。注解和 Service 二次校验共用同一份，避免两处字符串拼写不一致。
 */
public final class AdminPermissions {

    public static final String ADMIN_MANAGE = "admin.manage";
    public static final String ADMIN_READ = "admin.read";

    public static final String AUDIT_EXPORT = "audit.export";
    public static final String AUDIT_READ = "audit.read";

    public static final String CAREER_MANAGE = "career.manage";
    public static final String CAREER_READ = "career.read";

    public static final String MATCH_READ = "match.read";
    public static final String MATCH_REVIEW = "match.review";

    public static final String PARSE_READ = "parse.read";
    public static final String PARSE_RETRY = "parse.retry";
    public static final String PARSE_RULE = "parse.rule";

    public static final String REQUEST_PROCESS = "request.process";
    public static final String REQUEST_READ = "request.read";

    public static final String RULE_PUBLISH = "rule.publish";
    public static final String RULE_READ = "rule.read";
    public static final String RULE_ROLLBACK = "rule.rollback";
    public static final String RULE_WRITE = "rule.write";

    public static final String SETTINGS_READ = "settings.read";
    public static final String SETTINGS_UPDATE = "settings.update";

    public static final String USER_DELETE = "user.delete";
    public static final String USER_EXPORT = "user.export";
    public static final String USER_READ = "user.read";
    public static final String USER_STATUS = "user.status";

    private AdminPermissions() {
    }
}
