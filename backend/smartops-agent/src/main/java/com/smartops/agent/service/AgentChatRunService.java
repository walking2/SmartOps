package com.smartops.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.common.ErrorCode;
import com.smartops.agent.domain.AgentChatRun;
import com.smartops.agent.dto.LlmToolCall;
import com.smartops.agent.mapper.AgentChatRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Agent 流式 run 状态机服务，是 run 状态的唯一写入口。
 *
 * <p>两类对外方法：
 * <ul>
 *   <li>{@code safe*}：供流式编排（异步线程）调用，独立事务 + 吞掉 DataAccessException，
 *       run 表不可用时只告警不上抛，实时流式对话照常，仅丢失续跑能力（对齐
 *       {@code AgentToolExecuteService} 里工具日志的降级策略）。</li>
 *   <li>{@link #tryAcquireForResume} / {@link #markInterruptedIfZombie} / {@link #findByRunId}：
 *       供 resume 入口（请求线程）调用，异常按需传播给全局异常处理。</li>
 * </ul>
 * 所有写方法为 {@code REQUIRES_NEW}，与事件/工具日志一致：立即提交、不受外层业务事务影响。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentChatRunService {

    /** 续跑次数上限（含首跑）。 */
    private static final int MAX_ATTEMPT = 3;
    /** FAILED 后允许续跑的时效窗口（分钟）。 */
    private static final int RESUME_WINDOW_MINUTES = 30;

    /** 可续跑的错误码白名单（瞬时/外部依赖类错误，重试可能成功）。 */
    private static final Set<ErrorCode> RESUMABLE_ERROR_CODES = Set.of(
            ErrorCode.LLM_CALL_FAILED, ErrorCode.DATABASE_ERROR, ErrorCode.INTERNAL_ERROR);

    private final AgentChatRunMapper runMapper;
    private final ObjectMapper objectMapper;

    // ==================== 编排层降级写入口（safe*） ====================

    /** 创建 run 记录（run 表不可用时仅告警，不影响流式对话）。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void safeCreate(String runId, String conversationId, Long userId, String userMessage) {
        try {
            AgentChatRun run = new AgentChatRun();
            run.setRunId(runId);
            run.setSessionId(conversationId);
            run.setUserId(userId);
            run.setUserMessage(userMessage);
            runMapper.insert(run);
        } catch (DataAccessException exception) {
            warnDegraded("create", runId, exception);
        }
    }

    /** 路由完成检查点：phase=TOOL 并保存工具调用计划。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void safeAdvanceToTool(String runId, List<LlmToolCall> toolPlan) {
        try {
            runMapper.updatePhase(runId, RunPhase.TOOL.name(), writeToolPlan(toolPlan), null);
        } catch (DataAccessException exception) {
            warnDegraded("advanceToTool", runId, exception);
        }
    }

    /** 通用阶段推进检查点（如 SUMMARY / CLARIFY_RESUME），不改动阶段产出。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void safeAdvancePhase(String runId, RunPhase phase) {
        try {
            runMapper.updatePhase(runId, phase.name(), null, null);
        } catch (DataAccessException exception) {
            warnDegraded("advancePhase", runId, exception);
        }
    }

    /** 总结完成检查点：phase=ANSWER 并保存最终回答。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void safeAdvanceToAnswer(String runId, String finalAnswer) {
        try {
            runMapper.updatePhase(runId, RunPhase.ANSWER.name(), null, finalAnswer);
        } catch (DataAccessException exception) {
            warnDegraded("advanceToAnswer", runId, exception);
        }
    }

    /** 标记正常完成。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void safeMarkCompleted(String runId) {
        safeMarkTerminal(runId, "COMPLETED");
    }

    /** 标记澄清等待（终态，走原有澄清恢复而非 resume）。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void safeMarkWaitingUser(String runId) {
        safeMarkTerminal(runId, "WAITING_USER");
    }

    /** 标记已取消。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void safeMarkCancelled(String runId) {
        safeMarkTerminal(runId, "CANCELLED");
    }

    /**
     * 标记失败并返回实际落库的可续跑标记。
     *
     * @param phase        失败时所处阶段（参与 resumable 判定）
     * @param errorCode    错误码
     * @param errorMessage 安全错误文案
     * @return 已成功落库为 FAILED 且可续跑时返回 true；写失败或 run 非 RUNNING 返回 false
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean safeMarkFailed(String runId, RunPhase phase, ErrorCode errorCode, String errorMessage) {
        boolean resumable = isResumableError(errorCode, phase);
        try {
            int rows = runMapper.markFailed(runId, errorCode.name(), errorMessage, resumable);
            // 仅当确实把一条 RUNNING 标为 FAILED 时才认为可续跑，避免误导前端
            return rows > 0 && resumable;
        } catch (DataAccessException exception) {
            warnDegraded("markFailed", runId, exception);
            return false;
        }
    }

    // ==================== resume 入口写操作（异常传播） ====================

    /**
     * 乐观锁抢占续跑：FAILED→RUNNING 且 attempt+1。
     *
     * @return true 表示抢占成功（可续跑/未超次数/未过期/无并发冲突）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryAcquireForResume(String runId) {
        LocalDateTime earliest = LocalDateTime.now().minusMinutes(RESUME_WINDOW_MINUTES);
        return runMapper.tryAcquireForResume(runId, MAX_ATTEMPT, earliest) > 0;
    }

    /**
     * 僵尸 run 惰性检测：把数据库中残留为 RUNNING 的 run 标记为可续跑的 FAILED。
     * 调用方需先用内存注册器确认该 run 不再活跃，避免误标正在执行的 run。
     *
     * @return true 表示本次成功翻转（说明确为僵尸）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markInterruptedIfZombie(String runId) {
        return runMapper.markInterrupted(runId, ErrorCode.INTERNAL_ERROR.name(),
                "服务重启导致会话中断") > 0;
    }

    // ==================== 只读 ====================

    /** 按 run_id 查询 run 记录（异常向上传播，由调用方决定处理）。 */
    public AgentChatRun findByRunId(String runId) {
        return runMapper.selectByRunId(runId);
    }

    /**
     * 读取 run 当前阶段，供失败标记判定 resumable 使用（只读、容错）。
     *
     * @return run 当前 phase；记录缺失/存储异常/枚举非法时降级为 ROUTING
     */
    public RunPhase currentPhaseOrDefault(String runId) {
        try {
            AgentChatRun run = runMapper.selectByRunId(runId);
            if (run != null && run.getPhase() != null) {
                return RunPhase.valueOf(run.getPhase());
            }
        } catch (Exception exception) {
            log.warn("读取 run 阶段失败，按 ROUTING 处理。runId={}", runId, exception);
        }
        return RunPhase.ROUTING;
    }

    /**
     * 解析工具调用计划 JSON。
     *
     * @return 解析出的工具调用列表；为空或解析失败返回 null（触发续跑回退 ROUTING）
     */
    public List<LlmToolCall> parseToolPlan(String toolPlanJson) {
        if (toolPlanJson == null || toolPlanJson.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(toolPlanJson, new TypeReference<List<LlmToolCall>>() {
            });
        } catch (Exception exception) {
            log.warn("工具调用计划解析失败，将回退重新路由。json={}", toolPlanJson, exception);
            return null;
        }
    }

    /**
     * 判断某错误码在某阶段是否可续跑。
     *
     * @return 错误码属于可重试白名单、且阶段不是澄清恢复分支时返回 true
     */
    public boolean isResumableError(ErrorCode errorCode, RunPhase phase) {
        // 澄清恢复分支的挂起上下文已被消费、无法重放，一律不可续跑
        if (phase == RunPhase.CLARIFY_RESUME) {
            return false;
        }
        return RESUMABLE_ERROR_CODES.contains(errorCode);
    }

    // ==================== 内部辅助 ====================

    /** 标记终态的公共实现（吞 DataAccessException）。 */
    private void safeMarkTerminal(String runId, String status) {
        try {
            runMapper.markTerminal(runId, status);
        } catch (DataAccessException exception) {
            warnDegraded("markTerminal:" + status, runId, exception);
        }
    }

    /** 序列化工具调用计划；失败返回 null（续跑时回退重新路由）。 */
    private String writeToolPlan(List<LlmToolCall> toolPlan) {
        if (toolPlan == null || toolPlan.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(toolPlan);
        } catch (Exception exception) {
            log.warn("工具调用计划序列化失败，续跑将回退重新路由", exception);
            return null;
        }
    }

    /** run 表写入失败的统一降级告警。 */
    private void warnDegraded(String operation, String runId, DataAccessException exception) {
        log.warn("run 状态写入失败，降级为不影响实时流式（续跑能力受损）。op={}, runId={}",
                operation, runId, exception);
    }
}
