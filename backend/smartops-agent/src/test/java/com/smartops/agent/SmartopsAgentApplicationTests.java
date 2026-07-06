package com.smartops.agent;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * SmartopsAgentApplication 应用入口的单元测试：仅校验入口类存在，不启动 Spring 容器。
 */
class SmartopsAgentApplicationTests {

    /** 给定应用入口类，当直接引用其 Class 对象时，应能加载成功且无需数据库环境。 */
    @Test
    void applicationEntryExistsWithoutStartingDatabaseContext() {
        // 基础测试不启动 Spring 容器，避免单元测试依赖开发机上的 MySQL。
        assertNotNull(SmartopsAgentApplication.class);
    }

}
