package com.offerdesk;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 应用启动类。Mapper 分散在各业务模块下，因此按 @Mapper 注解扫描整个项目，
 * 避免模块拆分后遗漏 mapper；@EnableScheduling 启用提醒、清理与备份任务。
 *
 * <p>管理端（com.offerdesk.module.admin）与用户端（com.offerdesk.module.user）
 * 共用同一个 Spring 容器和同一个数据源，只靠包边界、路径前缀（/admin/**）
 * 和独立令牌做隔离，不拆服务。
 */
@SpringBootApplication
@EnableScheduling
@MapperScan(basePackages = "com.offerdesk", annotationClass = Mapper.class)
public class OfferDeskApplication {

    public static void main(String[] args) {
        SpringApplication.run(OfferDeskApplication.class, args);
    }
}
