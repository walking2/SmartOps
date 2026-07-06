package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolExecutor;
import com.smartops.agent.agent.AgentToolParam;

import java.util.List;
import java.util.Map;

/**
 * 第二阶段只读查询工具的公共定义辅助类。
 */
abstract class AbstractBusinessQueryTool implements AgentToolExecutor {
    /**
     * 创建只读业务工具的公共定义，统一工具类型和危险等级。
     */
    protected AgentToolDefinition definition(String description, String permissionCode,
                                             AgentToolParam... params) {
        AgentToolDefinition definition = new AgentToolDefinition();
        definition.setToolName(getToolName());
        definition.setDescription(description);
        definition.setToolType("QUERY");
        definition.setPermissionCode(permissionCode);
        definition.setDangerous(false);
        definition.setParams(List.of(params));
        return definition;
    }

    /** 创建默认 string 类型的工具参数。 */
    protected AgentToolParam param(String name, String description, boolean required) {
        return param(name, "string", description, required);
    }

    /**
     * 创建指定 JSON Schema 类型的工具参数。
     */
    protected AgentToolParam param(String name, String type, String description, boolean required) {
        AgentToolParam param = new AgentToolParam();
        param.setName(name);
        param.setType(type);
        param.setRequired(required);
        param.setDescription(description);
        return param;
    }

    /** 安全读取并清理字符串参数。 */
    protected String text(Map<String, Object> params, String name) {
        Object value = params == null ? null : params.get(name);
        return value == null || value.toString().isBlank() ? null : value.toString().trim();
    }

    /**
     * 读取整数参数，并把模型传参错误转换为明确的参数异常。
     */
    protected Integer integer(Map<String, Object> params, String name) {
        String value = text(params, name);
        if (value == null) return null;
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " 必须是整数");
        }
    }
}
