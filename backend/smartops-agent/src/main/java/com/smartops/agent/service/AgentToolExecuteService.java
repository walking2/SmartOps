package com.smartops.agent.service;

import com.smartops.agent.agent.AgentToolExecutor;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.domain.AgentToolLog;
import com.smartops.agent.dto.AgentToolExecuteRequest;
import com.smartops.agent.dto.AgentToolExecuteResult;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.security.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 工具执行服务。
 *
 * 在链路中的位置：AgentChatService / AgentChatStreamService 解析出大模型的
 * 工具调用后，统一交给本服务执行具体工具。
 *
 * 核心职责：
 * 1. 按工具名从注册中心找到执行器并校验调用权限。
 * 2. 执行工具并统一封装结果（成功/失败/需要澄清/耗时）。
 * 3. 记录工具调用日志（日志失败不阻断工具执行）。
 *
 * 约定：本服务不向上抛业务异常，所有失败都体现在返回结果的
 * success/errorMessage 字段中，由上层决定如何呈现。
 */
@Service
@Slf4j
public class AgentToolExecuteService {

    /** 工具注册中心：按工具名查找执行器。 */
    private final AgentToolRegistry agentToolRegistry;
    /** 工具调用日志服务：记录每次工具执行的入参、结果与耗时。 */
    private final AgentToolLogService agentToolLogService;
    /** 当前登录用户服务：执行前做工具权限校验。 */
    private final CurrentUserService currentUserService;

    public AgentToolExecuteService(AgentToolRegistry agentToolRegistry,
                                   AgentToolLogService agentToolLogService,
                                   CurrentUserService currentUserService) {
        this.agentToolRegistry = agentToolRegistry;
        this.agentToolLogService = agentToolLogService;
        this.currentUserService = currentUserService;
    }

    /**
     * 执行一次工具调用。
     *
     * 处理流程：参数校验 → 查找执行器 → 权限校验 → 写 pending 日志
     * → 执行工具 → 更新日志并封装统一结果。
     *
     * @param request 工具执行请求（工具名、参数、会话与用户信息）
     * @return 统一的执行结果，包含成功标记、业务数据、是否需要澄清与耗时
     */
    public AgentToolExecuteResult execute(AgentToolExecuteRequest request) {
        AgentToolExecuteResult result = new AgentToolExecuteResult();
        long startTime = System.nanoTime();

        // 参数校验失败不抛异常，返回失败结果由上层呈现
        if (request == null || !StringUtils.hasText(request.getToolName())) {
            result.setSuccess(false);
            result.setMessage("toolName 不能为空");
            result.setErrorMessage("toolName 不能为空");
            result.setCostTimeMs(elapsedMilliseconds(startTime));
            return result;
        }

        String toolName = request.getToolName();
        result.setToolName(toolName);
        // 返回参数使用副本，避免工具执行过程中修改原 Map 影响响应。
        result.setArguments(copyPublicArguments(request.getParams()));

        AgentToolExecutor executor = agentToolRegistry.getExecutor(toolName);
        if (executor == null) {
            result.setSuccess(false);
            result.setMessage("工具不存在：" + toolName);
            result.setErrorMessage("工具不存在：" + toolName);
            result.setCostTimeMs(elapsedMilliseconds(startTime));
            return result;
        }

        // 日志失败不得阻断工具执行，因此所有日志写入都通过安全包装方法调用。
        currentUserService.requirePermission(executor.getDefinition().getPermissionCode());

        AgentToolLog toolLog = safeCreatePendingLog(request, executor);
        try {
            Object data = executor.execute(request.getParams());
            long costTimeMs = elapsedMilliseconds(startTime);
            // 工具返回需要用户确认的结果时，标记澄清，由上层进入澄清等待流程
            boolean needClarification = data instanceof StockQueryResultDTO clarification
                    && clarification.isNeedConfirm();
            safeCompleteLog(toolLog, data, costTimeMs);
            result.setSuccess(true);
            result.setMessage(needClarification ? "工具需要用户确认参数" : "工具执行成功");
            result.setResult(data);
            result.setNeedClarification(needClarification);
            result.setCostTimeMs(costTimeMs);
            return result;
        } catch (Exception e) {
            long costTimeMs = elapsedMilliseconds(startTime);
            // 只有参数类异常的原始信息可对外展示，其余统一为通用文案防止泄漏内部细节
            String safeMessage = e instanceof IllegalArgumentException
                    ? e.getMessage() : "工具执行失败，请稍后重试";
            safeFailLog(toolLog, safeMessage, costTimeMs);
            log.error("工具执行失败，toolName={}", toolName, e);
            result.setSuccess(false);
            result.setMessage(safeMessage);
            result.setErrorMessage(safeMessage);
            result.setCostTimeMs(costTimeMs);
            return result;
        }
    }

    /** 安全创建 pending 状态的工具日志：失败仅告警，返回 null，不阻断执行。 */
    private AgentToolLog safeCreatePendingLog(AgentToolExecuteRequest request, AgentToolExecutor executor) {
        try {
            return agentToolLogService.createPending(request, executor.getDefinition());
        } catch (Exception exception) {
            log.warn("创建工具调用日志失败，toolName={}", request.getToolName(), exception);
            return null;
        }
    }

    /** 安全更新成功日志：失败仅告警，不影响工具结果返回。 */
    private void safeCompleteLog(AgentToolLog toolLog, Object data, long costTimeMs) {
        try {
            agentToolLogService.complete(toolLog, data, costTimeMs);
        } catch (Exception exception) {
            log.warn("更新工具成功日志失败，logId={}", toolLog == null ? null : toolLog.getId(), exception);
        }
    }

    /** 安全更新失败日志：失败仅告警，不影响工具结果返回。 */
    private void safeFailLog(AgentToolLog toolLog, String message, long costTimeMs) {
        try {
            agentToolLogService.fail(toolLog, message, costTimeMs);
        } catch (Exception exception) {
            log.warn("更新工具失败日志失败，logId={}", toolLog == null ? null : toolLog.getId(), exception);
        }
    }

    /** 计算从指定纳秒时间点到当前的耗时（毫秒）。 */
    private long elapsedMilliseconds(long startTime) {
        return (System.nanoTime() - startTime) / 1_000_000;
    }

    /** 复制可对外展示的工具参数（过滤下划线开头的框架内部参数）。 */
    private Map<String, Object> copyPublicArguments(Map<String, Object> params) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        if (params != null) {
            params.forEach((key, value) -> {
                // 下划线开头的是框架内部参数，不属于公开工具契约。
                if (!key.startsWith("_")) {
                    arguments.put(key, value);
                }
            });
        }
        return arguments;
    }
}
