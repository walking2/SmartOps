package com.smartops.agent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * SmartOps Agent 应用启动类。
 *
 * 负责引导整个 Spring Boot 应用，并扫描 MyBatis Mapper 接口所在包。
 */
@SpringBootApplication
@MapperScan("com.smartops.agent.mapper")
public class SmartopsAgentApplication {

    /**
     * 应用入口，启动 Spring Boot 容器。
     *
     * @param args 命令行启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(SmartopsAgentApplication.class, args);
    }

}
