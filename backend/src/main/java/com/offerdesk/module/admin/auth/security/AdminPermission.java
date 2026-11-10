package com.offerdesk.module.admin.auth.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 管理端接口所需的权限码，例如 user.read / user.status / rule.publish。
 *
 * <p>由 AdminAuthInterceptor 在进入控制器前强制校验：缺少对应权限直接 403，
 * 并往 audit_logs 记一条 result=DENIED 的拒绝记录。权限码清单与
 * schema-v1.9-admin.sql 的 admin_permissions 种子一一对应。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AdminPermission {

    /** 权限码，单值；一个接口只映射一个权限。 */
    String value();
}