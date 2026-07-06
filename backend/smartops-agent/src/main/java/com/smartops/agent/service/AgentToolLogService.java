package com.smartops.agent.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.domain.AgentToolLog;
import com.smartops.agent.dto.AgentToolExecuteRequest;
import com.smartops.agent.dto.AgentToolExecuteResult;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.knowledge.dto.KnowledgeSearchResult;
import com.smartops.agent.mapper.AgentToolLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 工具调用日志服务。日志使用独立事务，避免业务回滚时丢失失败记录。
 */
@Service
@RequiredArgsConstructor
public class AgentToolLogService {
    /** 未登录/未知用户的占位用户 ID。 */
    private static final long ANONYMOUS_USER_ID = 0L;

    /**
     * 续跑结果还原白名单：result_type 命中时反序列化为原始 DTO，保住上层 instanceof 语义
     * （如 extractKnowledgeSources 对 KnowledgeSearchResult、findClarification 对 StockQueryResultDTO）；
     * 未命中则降级为通用 Map（summarizeToolResult 只做 toJson，Map 也能正确进入 prompt）。
     */
    private static final Map<String, Class<?>> RESULT_TYPE_WHITELIST = Map.of(
            StockQueryResultDTO.class.getName(), StockQueryResultDTO.class,
            KnowledgeSearchResult.class.getName(), KnowledgeSearchResult.class);

    /** 工具日志表 Mapper。 */
    private final AgentToolLogMapper agentToolLogMapper;
    /** JSON 序列化器：参数与结果落库为 JSON。 */
    private final ObjectMapper objectMapper;

    /**
     * 工具执行前创建 PENDING 日志。
     *
     * @param request 工具名、参数、会话和用户问题
     * @param definition 工具类型及权限定义
     * @return 已回填数据库主键的日志对象
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AgentToolLog createPending(AgentToolExecuteRequest request, AgentToolDefinition definition) {
        AgentToolLog log = new AgentToolLog();
        log.setTraceId(hasText(request.getTraceId()) ? request.getTraceId() : UUID.randomUUID().toString());
        log.setRunId(request.getRunId());
        log.setToolCallId(request.getToolCallId());
        log.setSessionId(request.getConversationId());
        log.setUserId(request.getUserId() == null ? ANONYMOUS_USER_ID : request.getUserId());
        log.setUserQuestion(request.getUserQuestion());
        log.setToolName(request.getToolName());
        log.setToolType(defaultText(definition.getToolType(), "QUERY"));
        log.setPermissionCode(definition.getPermissionCode());
        // RBAC 尚未接入；这里只记录当前执行链路尚未实施权限拦截。
        log.setPermissionPassed(true);
        log.setRequestParams(toJson(withoutInternalParams(request.getParams())));
        log.setNormalizedParams(log.getRequestParams());
        log.setExecuteStatus("PENDING");
        agentToolLogMapper.insert(log);
        return log;
    }

    /**
     * 工具正常返回后更新成功或待澄清状态。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(AgentToolLog log, Object result, long costTimeMs) {
        if (log == null || log.getId() == null) {
            return;
        }
        boolean needsClarification = result instanceof StockQueryResultDTO data && data.isNeedConfirm();
        log.setExecuteStatus(needsClarification ? "NEED_CLARIFICATION" : "SUCCESS");
        log.setResultSummary(needsClarification ? "工具需要用户澄清参数" : "工具执行成功");
        log.setResultJson(toJson(result));
        // 记录结果对象类型，续跑复用时据此还原为原始 DTO，保住上层的 instanceof 判断
        log.setResultType(result == null ? null : result.getClass().getName());
        log.setCostTimeMs(toIntMilliseconds(costTimeMs));
        agentToolLogMapper.updateExecutionResult(log);
    }

    /**
     * 工具异常时记录安全错误信息和耗时。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(AgentToolLog log, String safeMessage, long costTimeMs) {
        if (log == null || log.getId() == null) {
            return;
        }
        log.setExecuteStatus("FAILED");
        log.setErrorMessage(safeMessage);
        log.setCostTimeMs(toIntMilliseconds(costTimeMs));
        agentToolLogMapper.updateExecutionResult(log);
    }

    /**
     * 查询指定 run 已成功的工具调用日志（续跑时复用结果用）。
     *
     * <p>只读、无事务；存储不可用时降级返回空列表，续跑将退化为全量重跑工具，天然安全。</p>
     *
     * @param runId 流式 run 编号
     * @return 该 run 下 execute_status=SUCCESS 且 tool_call_id 非空的日志，按 id 升序
     */
    public java.util.List<AgentToolLog> findSuccessResults(String runId) {
        try {
            return agentToolLogMapper.selectSuccessByRunId(runId);
        } catch (org.springframework.dao.DataAccessException exception) {
            // 存储不可用时不影响续跑，返回空列表即退化为全部工具重跑
            return java.util.List.of();
        }
    }

    /**
     * 把一条成功日志复原为工具执行结果（续跑复用用）。
     *
     * <p>result 按 result_type 白名单还原为原始 DTO，未命中降级为 Map；只复用 SUCCESS，
     * 故 needClarification 恒为 false。</p>
     *
     * @param log 已成功的工具日志
     * @return 复原后的工具执行结果（success=true）
     */
    public AgentToolExecuteResult toReusableResult(AgentToolLog log) {
        AgentToolExecuteResult execution = new AgentToolExecuteResult();
        execution.setToolName(log.getToolName());
        execution.setSuccess(true);
        execution.setNeedClarification(false);
        execution.setMessage("复用上次成功结果");
        execution.setCostTimeMs(log.getCostTimeMs() == null ? null : log.getCostTimeMs().longValue());
        execution.setArguments(readMap(log.getRequestParams()));
        execution.setResult(deserializeResult(log.getResultJson(), log.getResultType()));
        return execution;
    }

    /** 按 result_type 白名单反序列化结果；未命中或失败降级为通用 Map。 */
    private Object deserializeResult(String resultJson, String resultType) {
        if (resultJson == null || resultJson.isBlank()) {
            return null;
        }
        Class<?> target = resultType == null ? null : RESULT_TYPE_WHITELIST.get(resultType);
        try {
            if (target != null) {
                return objectMapper.readValue(resultJson, target);
            }
            return objectMapper.readValue(resultJson, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception exception) {
            // 反序列化失败不阻断续跑，降级为 null（总结阶段仍可基于其他结果生成回答）
            return null;
        }
    }

    /** 读取 JSON 参数快照为 Map（空或失败返回空 Map）。 */
    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception exception) {
            return new LinkedHashMap<>();
        }
    }

    /**
     * 过滤下划线开头的框架内部参数，避免污染业务审计参数。
     */
    private Map<String, Object> withoutInternalParams(Map<String, Object> params) {
        Map<String, Object> safeParams = new LinkedHashMap<>();
        if (params != null) {
            params.forEach((key, value) -> {
                if (!key.startsWith("_")) {
                    safeParams.put(key, value);
                }
            });
        }
        return safeParams;
    }

    /** 将工具参数或结果序列化为 JSON 供审计查询。 */
    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("工具日志 JSON 序列化失败", exception);
        }
    }

    /** 数据库耗时字段为 INT，因此对 long 做安全边界转换。 */
    private int toIntMilliseconds(long value) {
        return (int) Math.min(Math.max(value, 0), Integer.MAX_VALUE);
    }

    /** 判断字符串是否有非空白内容。 */
    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** 字符串为空白时返回默认值。 */
    private String defaultText(String value, String defaultValue) {
        return hasText(value) ? value : defaultValue;
    }
}
