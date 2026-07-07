package com.smartops.agent.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MyBatis Mapper XML 离线解析测试。
 *
 * <p>项目其余测试都不加载 MyBatis 上下文，XML 只有真正连库启动时才被解析。本测试用
 * MyBatis 自身在无数据库环境下解析全部 mapper XML，校验：DTD 合规、命名空间/别名可解析、
 * resultType 类可加载、语句 id 正确注册，避免 XML 语法或类型错误拖到运行期才暴露。</p>
 */
class MapperXmlParsingTest {

    /** 全部 mapper XML 资源路径（classpath 下）。 */
    private static final List<String> MAPPER_RESOURCES = List.of(
            "mapper/AgentChatMapper.xml",
            "mapper/AgentChatRunMapper.xml",
            "mapper/AgentToolLogMapper.xml",
            "mapper/AuthMapper.xml",
            "mapper/BusinessOperationMapper.xml",
            "mapper/KnowledgeSearchMapper.xml",
            "mapper/PurchaseSummaryMapper.xml",
            "mapper/StockMapper.xml",
            "mapper/VegetableAliasMapper.xml"
    );

    /** 给定全部 mapper XML，当用 MyBatis 解析时，应无异常且关键新增语句均已注册。 */
    @Test
    void allMapperXmlsParseAndRegisterStatements() throws Exception {
        Configuration configuration = new Configuration();
        // 与 application.yaml 中 mybatis 配置保持一致，保证解析条件相同
        configuration.setMapUnderscoreToCamelCase(true);

        for (String resource : MAPPER_RESOURCES) {
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(input, "找不到 mapper 资源: " + resource);
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }

        // 抽检本次新增/改动的语句已正确注册（覆盖 run 状态机与工具日志复用查询）
        assertTrue(configuration.hasStatement(
                "com.smartops.agent.mapper.AgentChatRunMapper.tryAcquireForResume"));
        assertTrue(configuration.hasStatement(
                "com.smartops.agent.mapper.AgentChatRunMapper.markFailed"));
        assertTrue(configuration.hasStatement(
                "com.smartops.agent.mapper.AgentChatRunMapper.selectByRunId"));
        assertTrue(configuration.hasStatement(
                "com.smartops.agent.mapper.AgentToolLogMapper.selectSuccessByRunId"));
        assertTrue(configuration.hasStatement(
                "com.smartops.agent.mapper.AgentChatMapper.selectSessionsByUser"));
        assertTrue(configuration.hasStatement(
                "com.smartops.agent.mapper.AgentChatMapper.softDeleteSession"));
    }
}
