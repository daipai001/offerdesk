package com.offerdesk;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 应用启动类。@MapperScan 必须指向 com.offerdesk.mapper，
 * 否则 MyBatis 注解 Mapper 不会被注册；@EnableScheduling 启用提醒扫描。
 */
@SpringBootApplication
@EnableScheduling
@MapperScan("com.offerdesk.mapper")
public class OfferDeskApplication {

    public static void main(String[] args) {
        SpringApplication.run(OfferDeskApplication.class, args);
    }
}
