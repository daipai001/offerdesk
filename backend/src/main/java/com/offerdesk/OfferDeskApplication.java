package com.offerdesk;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 应用启动类。@MapperScan 必须覆盖用户端与管理端两处 Mapper 包，
 * 否则 MyBatis 注解 Mapper 不会被注册；@EnableScheduling 启用提醒扫描。
 *
 * <p>管理端（com.offerdesk.admin）与用户端共用同一个 Spring 容器和同一个数据源，
 * 只靠包边界、路径前缀（/admin/**）和独立令牌做隔离，不拆服务。
 */
@SpringBootApplication
@EnableScheduling
@MapperScan({"com.offerdesk.user.mapper", "com.offerdesk.admin.mapper"})
public class OfferDeskApplication {

    public static void main(String[] args) {
        SpringApplication.run(OfferDeskApplication.class, args);
    }
}
