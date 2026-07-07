package com.smartops.agent.service;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.agent.client.LlmClient;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import com.smartops.agent.common.RunCancelledException;
import com.smartops.agent.context.PendingToolCallContext;
import com.smartops.agent.deepseek.dto.LlmToolResult;
import com.smartops.agent.domain.AgentChatRun;
import com.smartops.agent.domain.AgentToolLog;
import com.smartops.agent.dto.AgentChatRequest;
import com.smartops.agent.dto.AgentChatResponse;
import com.smartops.agent.dto.AgentStreamEvent;
import com.smartops.agent.dto.AgentToolExecuteRequest;
import com.smartops.agent.dto.AgentToolExecuteResult;
import com.smartops.agent.dto.ConversationMessage;
import com.smartops.agent.dto.LlmChatResponse;
import com.smartops.agent.dto.LlmToolCall;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.dto.VegetableAliasDTO;
import com.smartops.agent.knowledge.dto.KnowledgeSearchResult;
import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import com.smartops.agent.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Streaming chat service.
 *
 * Responsibilities:
 * 1. Create and manage one streaming run for each user message.
 * 2. Emit lifecycle / tool / answer events in order.
 * 3. Record per-step cost time so the frontend can show where time is spent.
 *
 * Agent 流式对话编排服务（SSE 版本，与同步版 {@link AgentChatService} 平行）。
 *
 * 在整体链路中的位置：
 * Controller 接收请求 → 本服务创建 run 并交给 {@link AgentChatStreamRegistry} 异步执行
 * → 执行过程中通过 {@link AgentChatStepService} 持久化并推送事件
 * → 前端通过 SSE 实时接收，断线后可用 runId + Last-Event-ID 重连补发。
 *
 * 核心职责：
 * 1. 每条用户消息创建一个 run（runId 标识一次流式执行的完整生命周期）。
 * 2. 按顺序推送生命周期 / 意图识别 / 工具执行 / 澄清 / 答案分片等事件。
 * 3. 在各阶段之间设置取消检查点，支持用户中途取消。
 * 4. 支持断线重连：优先重放数据库中的历史事件，再挂接到仍在执行的 run 上。
 *
 * 线程模型：startStream 在请求线程中只负责建 run，processRun 由注册器在
 * 独立线程池中异步执行，事件推送经 stepService 统一落库并广播。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentChatStreamService {

    /** 最终答案按固定长度切片推送，模拟逐字输出的打字机效果。 */
    private static final int ANSWER_CHUNK_SIZE = 24;

    /** 工具注册中心：提供当前系统所有可用工具定义。 */
    private final AgentToolRegistry agentToolRegistry;
    /** 工具执行服务：按工具名和参数执行具体工具。 */
    private final AgentToolExecuteService agentToolExecuteService;
    /** 大模型客户端（当前实现为 DeepSeek）。 */
    private final LlmClient llmClient;
    /** 澄清上下文服务：保存/恢复待用户确认的工具调用。 */
    private final AgentClarificationService agentClarificationService;
    /** 会话服务：负责多轮历史的读取与本轮消息的持久化。 */
    private final AgentConversationService agentConversationService;
    /** 当前登录用户服务：用于鉴权与归属校验。 */
    private final CurrentUserService currentUserService;
    /** 流式 run 内存注册器：管理 run 生命周期、emitter 挂接与取消标记。 */
    private final AgentChatStreamRegistry streamRegistry;
    /** 步骤事件服务：事件落库、分配 eventId 并推送给已挂接的 emitter。 */
    private final AgentChatStepService stepService;
    /** run 状态机服务：阶段检查点、失败/终态标记、续跑抢占。 */
    private final AgentChatRunService runService;
    /** 工具日志服务：续跑时按 run 捞取已成功的工具结果复用。 */
    private final AgentToolLogService agentToolLogService;

    /**
     * 开启一次流式对话（SSE 入口）。
     *
     * 当前请求线程只负责创建 run 并立即返回 emitter，
     * 真正的编排逻辑（processRun）由注册器提交到异步线程执行，
     * 避免阻塞 HTTP 请求线程。
     *
     * @param request 用户问题请求体（message 必填，conversationId 可选，缺省时新建会话）
     * @return 绑定到本次 run 的 SseEmitter，前端据此接收流式事件
     */
    public SseEmitter startStream(AgentChatRequest request) {
        validateRequest(request);

        String userMessage = request.getMessage().trim();
        // 未传会话 ID 时视为新会话，生成新的 conversationId
        String conversationId = StringUtils.hasText(request.getConversationId())
                ? request.getConversationId() : UUID.randomUUID().toString();
        Long userId = currentUserService.getUserId();
        String runId = UUID.randomUUID().toString();

        // 先落 run 记录（失败仅告警，不影响实时流式），保证 run 行先于任何事件存在
        runService.safeCreate(runId, conversationId, userId, userMessage);
        // 注意：userId 必须在请求线程中先取好，异步线程里没有登录上下文
        return streamRegistry.createRun(runId, conversationId, userId,
                () -> processRun(runId, conversationId, userId, userMessage));
    }

    /**
     * SSE 断线重连。
     *
     * 处理流程：
     * 1. 从 Last-Event-ID 请求头或显式参数解析事件游标；
     * 2. 校验 run 归属，禁止读取他人的流式会话；
     * 3. run 仍在执行时把新 emitter 挂接到注册器（后续新事件实时推送），
     *    run 已结束时只做历史重放；
     * 4. 补发游标之后的历史事件，已结束的 run 补发完即关闭连接。
     *
     * @param runId             要重连的流式 run 标识
     * @param lastEventIdHeader 浏览器自动携带的 Last-Event-ID 请求头（可为空）
     * @param afterEventId      显式指定的事件游标，优先级高于请求头（可为空）
     * @return 用于继续接收事件的 SseEmitter
     */
    public SseEmitter reconnect(String runId, String lastEventIdHeader, Long afterEventId) {
        long cursor = resolveCursor(lastEventIdHeader, afterEventId);
        // 归属校验：run 记录不存在报参数错误，非本人访问直接拒绝
        Long currentUserId = currentUserService.getUserId();
        Long ownerId = stepService.findRunUserId(runId);
        if (ownerId == null) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "流式会话不存在");
        }
        if (!ownerId.equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        // 僵尸检测：内存已无此 run 但 run 表仍是 RUNNING（服务重启中断），
        // 标记为可续跑的 FAILED 并补发一条 resumable 的 error 事件，让前端重连即看到“继续”按钮。
        // 该事件先落库，随后 sendReplay 会把它一并补发给本次重连的 emitter。
        if (!streamRegistry.isActive(runId)) {
            AgentChatRun run = safeFindRun(runId);
            if (run != null && "RUNNING".equals(run.getStatus()) && runService.markInterruptedIfZombie(runId)) {
                AgentStreamEvent event = errorEvent(runId, run.getSessionId(),
                        ErrorCode.INTERNAL_ERROR.name(), "服务重启导致会话中断");
                event.getData().put("resumable", true);
                publish(event, currentUserId);
            }
        }

        SseEmitter emitter;
        if (streamRegistry.isActive(runId)) {
            // run 还在执行：挂接到注册器，重放结束后可继续收到新事件；
            // 挂接失败（如恰好并发结束）则退化为只重放历史的临时 emitter
            emitter = streamRegistry.attachEmitter(runId);
            if (emitter == null) {
                emitter = new SseEmitter(0L);
            }
        } else {
            // run 已结束：只需要一个临时 emitter 用于补发历史事件
            emitter = new SseEmitter(0L);
        }

        // 先补发游标之后的历史事件，保证前端不丢事件
        sendReplay(emitter, runId, cursor);
        if (!streamRegistry.isActive(runId)) {
            // 已结束的 run 补发完历史后直接关闭连接
            emitter.complete();
        }
        return emitter;
    }

    /**
     * 请求取消一次流式 run。
     *
     * 取消是协作式的：这里只在注册器中打取消标记，
     * 执行线程会在下一个取消检查点（checkCancelled）感知并中止。
     *
     * @param runId 要取消的流式 run 标识
     * @return true 表示成功打上取消标记；false 表示 run 已不在执行中
     */
    public boolean cancel(String runId) {
        // 归属校验：只允许取消自己的 run
        Long currentUserId = currentUserService.getUserId();
        Long ownerId = stepService.findRunUserId(runId);
        if (ownerId == null) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "流式会话不存在");
        }
        if (!ownerId.equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return streamRegistry.requestCancel(runId);
    }

    /**
     * 续跑一次失败的流式 run。
     *
     * <p>与 {@link #reconnect} 的区别：reconnect 只重放/挂接仍在执行的 run；resume 针对已 FAILED
     * （含服务重启中断的僵尸 run），从断点阶段重新驱动编排，新事件继续追加到同一 runId 下。</p>
     *
     * <p>并发双防线：DB 乐观锁抢占（{@code tryAcquireForResume}）+ 内存 putIfAbsent（createRun）。</p>
     *
     * @param runId 要续跑的流式 run 标识
     * @return 续跑的 SSE 事件流发射器
     * @throws BusinessException run 不存在/越权/仍在执行/终态/不满足续跑条件时抛出
     */
    public SseEmitter resumeStream(String runId) {
        Long currentUserId = currentUserService.getUserId();
        AgentChatRun run = runService.findByRunId(runId);
        if (run == null) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "流式会话不存在");
        }
        if (!run.getUserId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        // 仍在执行：应走重连而非续跑
        if (streamRegistry.isActive(runId)) {
            throw new BusinessException(ErrorCode.RUN_NOT_RESUMABLE, "该流式会话仍在执行中，请使用重连");
        }
        // 僵尸检测：DB=RUNNING 但内存已无此 run（服务重启中断），翻转为可续跑的 FAILED 后重读
        if ("RUNNING".equals(run.getStatus())) {
            runService.markInterruptedIfZombie(runId);
            run = runService.findByRunId(runId);
        }
        // 终态差异化拦截，给前端可读文案
        switch (run.getStatus()) {
            case "WAITING_USER" -> throw new BusinessException(ErrorCode.RUN_NOT_RESUMABLE,
                    "该会话正在等待您确认，请直接回复候选项或“取消”");
            case "CANCELLED" -> throw new BusinessException(ErrorCode.RUN_NOT_RESUMABLE, "已取消的会话不支持续跑");
            case "COMPLETED" -> throw new BusinessException(ErrorCode.RUN_NOT_RESUMABLE, "该会话已正常完成");
            default -> { }
        }
        // 第一道并发防线：乐观锁抢占（同时校验 resumable / attempt<3 / 30 分钟窗口）
        if (!runService.tryAcquireForResume(runId)) {
            throw new BusinessException(ErrorCode.RUN_NOT_RESUMABLE,
                    "该会话当前不可续跑（可能已被续跑、超过次数上限或已过期）");
        }

        AgentChatRun acquired = runService.findByRunId(runId);
        try {
            // 第二道并发防线：注册器 putIfAbsent（重复 runId 抛 IllegalStateException）
            return streamRegistry.createRun(runId, acquired.getSessionId(), currentUserId,
                    () -> processResume(acquired));
        } catch (IllegalStateException conflict) {
            // DB 抢占成功但内存已有同名 run：回滚为 FAILED(resumable) 避免状态卡死
            runService.safeMarkFailed(runId, parsePhase(acquired.getPhase()),
                    ErrorCode.INTERNAL_ERROR, "续跑并发冲突，请稍后重试");
            throw new BusinessException(ErrorCode.RUN_NOT_RESUMABLE, "该会话正在被续跑");
        }
    }

    /**
     * 续跑编排（在注册器的异步线程中执行）。
     *
     * <p>先推一条 resume 生命周期事件，重建历史与断点上下文（逐级向前回退校验），
     * 再用与首跑完全相同的 {@link #runPhases} 从断点阶段执行。</p>
     */
    private void processResume(AgentChatRun run) {
        String runId = run.getRunId();
        String conversationId = run.getSessionId();
        Long userId = run.getUserId();
        int attempt = run.getAttempt() == null ? 0 : run.getAttempt();

        // 复用 eventType="step"，避免前端遇到未知事件类型
        publish(stepEvent(runId, conversationId, "resume", "lifecycle", "断点续跑", "RUNNING",
                "从断点继续执行（第 " + attempt + " 次尝试）",
                Map.of("phase", String.valueOf(run.getPhase()), "attempt", attempt)), userId);
        try {
            RunContext ctx = newContext(runId, conversationId, userId, run.getUserMessage(), null);
            // 不重跑 beginTurn：只重建历史（剔除已落库的本轮 USER 消息，缺失则幂等补插）
            ctx.history = agentConversationService.loadHistoryForResume(userId, conversationId, run.getUserMessage());
            checkCancelled(runId, conversationId, userId);

            RunPhase entry = parsePhase(run.getPhase());
            if (entry == RunPhase.CLARIFY_RESUME) {
                throw new BusinessException(ErrorCode.RUN_NOT_RESUMABLE, "澄清恢复流程不支持断点续跑，请重新提问");
            }
            entry = rebuildContextForResume(ctx, run, entry);
            runPhases(ctx, entry);
        } catch (RunCancelledException exception) {
            runService.safeMarkCancelled(runId);
            publish(runEvent(runId, conversationId, "run_completed", "本轮已取消", "CANCELLED"), userId);
        } catch (BusinessException exception) {
            failRun(runId, conversationId, userId, exception.getErrorCode(), exception.getMessage());
        } catch (Exception exception) {
            log.error("流式对话续跑失败，runId={}", runId, exception);
            failRun(runId, conversationId, userId, ErrorCode.INTERNAL_ERROR,
                    ErrorCode.INTERNAL_ERROR.getDefaultMessage());
        }
    }

    /**
     * 重建断点上下文并确定实际进入阶段。
     *
     * <p>逐级向前回退：断点越靠后越依赖前序产出，任一产出缺失/损坏就回退一级重算
     * （回退只多花一次调用、不会出错）：ANSWER→SUMMARY→TOOL→ROUTING。</p>
     *
     * @return 校验后实际可进入的阶段
     */
    private RunPhase rebuildContextForResume(RunContext ctx, AgentChatRun run, RunPhase entry) {
        // ROUTING 断点：从头重跑，无需恢复任何上下文
        if (entry == RunPhase.ROUTING) {
            return RunPhase.ROUTING;
        }
        // ANSWER 断点且答案完好：直接重放答案，无需工具计划与结果
        if (entry == RunPhase.ANSWER && StringUtils.hasText(run.getFinalAnswer())) {
            ctx.finalAnswer = run.getFinalAnswer();
            return RunPhase.ANSWER;
        }
        // 答案丢失的 ANSWER 断点：视同从 SUMMARY 重新生成答案
        if (entry == RunPhase.ANSWER) {
            entry = RunPhase.SUMMARY;
        }

        // TOOL / SUMMARY 都需要工具计划；丢失或损坏则回退重新路由
        ctx.toolCalls = runService.parseToolPlan(run.getToolPlanJson());
        if (ctx.toolCalls == null || ctx.toolCalls.isEmpty()) {
            return RunPhase.ROUTING;
        }
        ctx.reusableResults = rehydrateSuccessResults(ctx.runId, ctx.toolCalls);

        if (entry == RunPhase.SUMMARY) {
            if (ctx.reusableResults.keySet().containsAll(toolCallIds(ctx.toolCalls))) {
                // 全部结果可复原：按计划顺序组装，直接进 SUMMARY
                ctx.toolResults = orderByPlan(ctx.toolCalls, ctx.reusableResults);
                return RunPhase.SUMMARY;
            }
            // 结果不全（如日志曾写失败）：回退 TOOL 部分重跑
            return RunPhase.TOOL;
        }
        // TOOL 断点：phaseTool 复用命中的、重跑缺失的
        return RunPhase.TOOL;
    }

    /**
     * 从工具日志复原本 run 已成功的工具结果，按 toolCallId 归并（同键取最新一条 SUCCESS）。
     * 只保留工具计划中存在的 toolCallId，防脏数据。
     */
    private Map<String, LlmToolResult> rehydrateSuccessResults(String runId, List<LlmToolCall> toolCalls) {
        if (toolCalls == null || toolCalls.isEmpty()) {
            return Map.of();
        }
        Set<String> validIds = toolCallIds(toolCalls);
        Map<String, LlmToolResult> results = new HashMap<>();
        // findSuccessResults 按 id 升序返回，覆盖写入即“同 toolCallId 取最新”
        for (AgentToolLog log : agentToolLogService.findSuccessResults(runId)) {
            if (log.getToolCallId() == null || !validIds.contains(log.getToolCallId())) {
                continue;
            }
            AgentToolExecuteResult execution = agentToolLogService.toReusableResult(log);
            LlmToolResult toolResult = new LlmToolResult();
            toolResult.setToolCallId(log.getToolCallId());
            toolResult.setToolName(log.getToolName());
            toolResult.setResult(execution);
            results.put(log.getToolCallId(), toolResult);
        }
        return results;
    }

    /** 按工具计划顺序组装工具结果列表（跳过缺失项）。 */
    private List<LlmToolResult> orderByPlan(List<LlmToolCall> toolCalls, Map<String, LlmToolResult> byId) {
        List<LlmToolResult> ordered = new ArrayList<>();
        for (LlmToolCall call : toolCalls) {
            if (call == null) {
                continue;
            }
            LlmToolResult result = byId.get(call.getToolCallId());
            if (result != null) {
                ordered.add(result);
            }
        }
        return ordered;
    }

    /** 提取工具计划中的全部非空 toolCallId。 */
    private Set<String> toolCallIds(List<LlmToolCall> toolCalls) {
        return toolCalls.stream()
                .filter(Objects::nonNull)
                .map(LlmToolCall::getToolCallId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /** 容错读取 run 记录（存储异常时返回 null，不打断重连主流程）。 */
    private AgentChatRun safeFindRun(String runId) {
        try {
            return runService.findByRunId(runId);
        } catch (Exception exception) {
            log.warn("读取 run 记录失败，跳过僵尸检测。runId={}", runId, exception);
            return null;
        }
    }

    /** 解析阶段名，非法/为空回退 ROUTING。 */
    private RunPhase parsePhase(String phase) {
        if (phase == null) {
            return RunPhase.ROUTING;
        }
        try {
            return RunPhase.valueOf(phase);
        } catch (IllegalArgumentException exception) {
            return RunPhase.ROUTING;
        }
    }

    /**
     * 流式 run 的主编排逻辑（首跑，在注册器的异步线程中执行）。
     *
     * 阶段顺序：run_started → 加载历史 →（澄清恢复分支）→ 意图识别
     * → 工具执行 →（澄清等待分支）→ 结果总结 → 答案分片输出 → run_completed。
     * 意图识别/工具/总结/答案四阶段拆入 {@link #runPhases}，阶段边界写 run 状态检查点，
     * 事件序列与拆分前保持一致；检查点均走 {@code safe*} 降级，不影响实时流式。
     */
    private void processRun(String runId, String conversationId, Long userId, String userMessage) {
        // 生命周期事件：run 开始
        publish(runEvent(runId, conversationId, "run_started", "会话已开始", "RUNNING"), userId);
        try {
            // 开启本轮对话：持久化用户消息并加载多轮历史
            List<ConversationMessage> history = agentConversationService.beginTurn(
                    userId, conversationId, userMessage);
            checkCancelled(runId, conversationId, userId);

            // 澄清恢复分支：上一轮在等用户从候选项中确认，
            // 本条消息不走意图识别，直接尝试恢复挂起的工具调用
            PendingToolCallContext pending = agentClarificationService.getPendingContext(conversationId);
            if (pending != null) {
                // 挂起上下文会被消费、无法重放，标记为不可续跑分支
                runService.safeAdvancePhase(runId, RunPhase.CLARIFY_RESUME);
                AgentChatResponse response = resumePendingCall(
                        runId, conversationId, userId, userMessage, history, pending);
                finishRun(runId, conversationId, userId, response);
                return;
            }

            // 首跑从 ROUTING 阶段进入统一驱动
            RunContext ctx = newContext(runId, conversationId, userId, userMessage, history);
            runPhases(ctx, RunPhase.ROUTING);
        } catch (RunCancelledException exception) {
            // 取消信号：专用异常类型，按正常结束（CANCELLED）收尾，不算错误
            runService.safeMarkCancelled(runId);
            publish(runEvent(runId, conversationId, "run_completed", "本轮已取消", "CANCELLED"), userId);
        } catch (BusinessException exception) {
            failRun(runId, conversationId, userId, exception.getErrorCode(), exception.getMessage());
        } catch (Exception exception) {
            // 兜底异常：只对外暴露通用错误文案，详细堆栈记录到日志
            log.error("流式对话处理失败，runId={}", runId, exception);
            failRun(runId, conversationId, userId, ErrorCode.INTERNAL_ERROR,
                    ErrorCode.INTERNAL_ERROR.getDefaultMessage());
        }
    }

    /**
     * 阶段驱动：首跑从 ROUTING 进入，续跑从断点 phase 进入，各阶段代码只执行一次。
     *
     * <p>ROUTING 直答、TOOL 澄清等待会在阶段内部 finishRun 并置 {@code ctx.finished}，
     * 提前收尾。</p>
     *
     * @param ctx   本次执行上下文
     * @param entry 进入阶段（首跑 ROUTING；续跑为断点阶段）
     */
    private void runPhases(RunContext ctx, RunPhase entry) {
        if (RunPhase.ROUTING.shouldRun(entry)) {
            phaseRouting(ctx);
            if (ctx.finished) {
                return;
            }
        }
        if (RunPhase.TOOL.shouldRun(entry)) {
            phaseTool(ctx);
            if (ctx.finished) {
                return;
            }
        }
        if (RunPhase.SUMMARY.shouldRun(entry)) {
            phaseSummary(ctx);
        }
        phaseAnswer(ctx);
    }

    /**
     * 意图识别阶段：判断是否需要工具；直答则提前收尾。
     * 事件与原实现一致（llm-routing RUNNING/SUCCESS）；阶段末写 phase=TOOL 检查点。
     */
    private void phaseRouting(RunContext ctx) {
        // 意图识别阶段：单独计时，便于前端区分路由、工具、总结各自的耗时
        List<AgentToolDefinition> tools = agentToolRegistry.getAvailableTools();
        long llmRoutingStartedAt = System.nanoTime();
        publish(stepEvent(ctx.runId, ctx.conversationId, "llm-routing", "llm", "意图识别", "RUNNING",
                "正在判断是否需要调用工具", null), ctx.userId);
        LlmChatResponse llmResponse = llmClient.chatWithTools(ctx.userMessage, ctx.history, tools);
        publish(stepEvent(ctx.runId, ctx.conversationId, "llm-routing", "llm", "意图识别", "SUCCESS",
                Boolean.TRUE.equals(llmResponse.getNeedToolCall()) ? "已规划工具调用" : "无需工具调用",
                null, elapsedMillis(llmRoutingStartedAt)), ctx.userId);

        // 无需工具：大模型直接给出答案，跳过工具执行与总结阶段
        if (Boolean.FALSE.equals(llmResponse.getNeedToolCall())) {
            finishRun(ctx.runId, ctx.conversationId, ctx.userId,
                    response(llmResponse.getAnswer(), ctx.conversationId, false, List.of(), List.of()));
            ctx.finished = true;
            return;
        }

        List<LlmToolCall> toolCalls = llmResponse.getToolCall();
        if (toolCalls == null || toolCalls.isEmpty()) {
            throw new BusinessException(ErrorCode.LLM_CALL_FAILED, "大模型未返回有效的工具调用信息");
        }
        ctx.toolCalls = toolCalls;
        // 检查点：路由完成，phase=TOOL 并保存工具调用计划
        runService.safeAdvanceToTool(ctx.runId, toolCalls);
    }

    /**
     * 工具执行阶段：逐个执行工具；命中澄清则提前收尾。
     * 事件与原实现一致；阶段末写 phase=SUMMARY 检查点。
     */
    private void phaseTool(RunContext ctx) {
        // 复用感知：续跑时 reusableResults 命中的工具直接复用，首跑为空 Map、行为同原方法
        ctx.toolResults = executeToolCalls(ctx.runId, ctx.conversationId, ctx.userId,
                ctx.toolCalls, ctx.userMessage, ctx.reusableResults);
        checkCancelled(ctx.runId, ctx.conversationId, ctx.userId);

        // 澄清等待分支：工具要求用户从候选项中确认时，
        // 推送 WAITING_USER 事件并提前结束本轮，等下一条消息恢复
        AgentChatResponse clarification = findClarification(ctx.toolResults, ctx.conversationId);
        if (clarification != null) {
            publish(stepEvent(ctx.runId, ctx.conversationId, "clarification", "clarification", "等待用户确认",
                    "WAITING_USER", clarification.getAnswer(), Map.of(
                            "conversationId", clarification.getConversationId(),
                            "candidates", clarification.getCandidates(),
                            "needClarification", true)), ctx.userId);
            finishRun(ctx.runId, ctx.conversationId, ctx.userId, clarification);
            ctx.finished = true;
            return;
        }
        // 检查点：全部工具已完成，phase=SUMMARY
        runService.safeAdvancePhase(ctx.runId, RunPhase.SUMMARY);
    }

    /**
     * 总结阶段：把工具结果交回大模型生成最终回答。
     * 事件与原实现一致（llm-summary RUNNING/SUCCESS）；阶段末写 phase=ANSWER 检查点。
     */
    private void phaseSummary(RunContext ctx) {
        long llmSummaryStartedAt = System.nanoTime();
        publish(stepEvent(ctx.runId, ctx.conversationId, "llm-summary", "llm", "总结结果", "RUNNING",
                "正在生成最终回答", null), ctx.userId);
        ctx.finalAnswer = llmClient.summarizeToolResult(
                ctx.userMessage, ctx.history, ctx.toolCalls, ctx.toolResults);
        publish(stepEvent(ctx.runId, ctx.conversationId, "llm-summary", "llm", "总结结果", "SUCCESS",
                "最终回答已生成", null, elapsedMillis(llmSummaryStartedAt)), ctx.userId);
        // 检查点：总结完成，phase=ANSWER 并保存最终回答
        runService.safeAdvanceToAnswer(ctx.runId, ctx.finalAnswer);
    }

    /** 答案阶段：输出最终答案并收尾（含知识来源）。事件与原实现一致。 */
    private void phaseAnswer(RunContext ctx) {
        finishRun(ctx.runId, ctx.conversationId, ctx.userId, response(
                ctx.finalAnswer, ctx.conversationId, false, List.of(),
                extractKnowledgeSources(ctx.toolResults == null ? List.of() : ctx.toolResults)));
    }

    /** 构造一次 run 编排的执行上下文（首跑复用结果为空）。 */
    private RunContext newContext(String runId, String conversationId, Long userId,
                                  String userMessage, List<ConversationMessage> history) {
        RunContext ctx = new RunContext();
        ctx.runId = runId;
        ctx.conversationId = conversationId;
        ctx.userId = userId;
        ctx.userMessage = userMessage;
        ctx.history = history;
        ctx.reusableResults = Map.of();
        return ctx;
    }

    /**
     * 标记 run 失败并推送 error 事件（error 事件 data 新增 resumable 键，向后兼容）。
     * 先落库为 FAILED 再发事件，保证前端收到 error 时 run 表状态已就绪。
     */
    private void failRun(String runId, String conversationId, Long userId, ErrorCode code, String message) {
        // 按 run 当前所处阶段判定是否可续跑（CLARIFY_RESUME 分支永不可续）
        boolean resumable = runService.safeMarkFailed(
                runId, runService.currentPhaseOrDefault(runId), code, message);
        AgentStreamEvent event = errorEvent(runId, conversationId, code.name(), message);
        event.getData().put("resumable", resumable);
        publish(event, userId);
    }

    /** 一次 run 编排的执行上下文（首跑与续跑共用）。 */
    private static final class RunContext {
        private String runId;
        private String conversationId;
        private Long userId;
        private String userMessage;
        /** 多轮历史（首跑来自 beginTurn，续跑来自 loadHistoryForResume）。 */
        private List<ConversationMessage> history;
        /** 工具调用计划（ROUTING 产出，续跑时从 tool_plan_json 恢复）。 */
        private List<LlmToolCall> toolCalls;
        /** 续跑时按 toolCallId 复用的已成功结果（首跑为空 Map）。 */
        private Map<String, LlmToolResult> reusableResults = Map.of();
        /** 工具执行结果（TOOL 产出）。 */
        private List<LlmToolResult> toolResults;
        /** 最终回答（SUMMARY 产出，续跑时从 final_answer 恢复）。 */
        private String finalAnswer;
        /** 是否已在某阶段内提前收尾（直答/澄清等待）。 */
        private boolean finished;
    }

    /**
     * 澄清恢复：用户对上一轮候选项作出回复后，恢复挂起的工具调用。
     *
     * 用户消息只有三种走向：取消（清空上下文并结束）、
     * 命中某个候选项（补全参数后重放工具调用并总结）、
     * 未命中（继续等待，保持澄清状态）。
     */
    private AgentChatResponse resumePendingCall(String runId, String conversationId, Long userId,
                                                String userMessage, List<ConversationMessage> history,
                                                PendingToolCallContext pending) {
        // 用户明确放弃：清空挂起上下文，本轮直接结束
        if (isCancelMessage(userMessage)) {
            agentClarificationService.clearPendingContext(conversationId);
            return response("已取消本次查询", conversationId, false, List.of(), List.of());
        }

        // 按标准名或别名（忽略大小写）匹配用户选择的候选项
        VegetableAliasDTO selected = pending.getCandidates().stream()
                .filter(candidate -> userMessage.equalsIgnoreCase(candidate.getStandardName())
                        || userMessage.equalsIgnoreCase(candidate.getAliasName()))
                .findFirst()
                .orElse(null);
        if (selected == null) {
            // 未命中候选项：保持澄清状态，提示用户重新选择
            return response("请选择候选项中的具体菜品，或回复“取消”。", conversationId,
                    true, pending.getCandidates(), List.of());
        }

        // 命中候选项：消费掉挂起上下文，用标准名补全原工具参数
        agentClarificationService.consumePendingContext(conversationId);
        Map<String, Object> arguments = new HashMap<>(pending.getArguments());
        arguments.put(pending.getFieldName(), selected.getStandardName());
        arguments.put("_conversationId", conversationId);

        LlmToolCall toolCall = new LlmToolCall();
        toolCall.setToolCallId("clarification-" + UUID.randomUUID());
        toolCall.setToolName(pending.getToolName());
        toolCall.setArguments(arguments);

        List<LlmToolResult> toolResults = executeToolCalls(
                runId, conversationId, userId, List.of(toolCall), userMessage);
        // 恢复后仍可能再次触发澄清（如补全后依旧多义），需要递归式处理
        AgentChatResponse clarification = findClarification(toolResults, conversationId);
        if (clarification != null) {
            return clarification;
        }
        String answer = llmClient.summarizeToolResult(userMessage, history, List.of(toolCall), toolResults);
        return response(answer, conversationId, false, List.of(), extractKnowledgeSources(toolResults));
    }

    /**
     * 顺序执行大模型规划的工具调用列表。
     *
     * 每个工具执行前后各推送一条 step 事件（RUNNING → SUCCESS/FAILED），
     * 每个工具执行前都有取消检查点。
     */
    private List<LlmToolResult> executeToolCalls(String runId, String conversationId, Long userId,
                                                 List<LlmToolCall> toolCalls, String userQuestion) {
        // 首跑：无可复用结果，行为与原实现完全一致
        return executeToolCalls(runId, conversationId, userId, toolCalls, userQuestion, Map.of());
    }

    /**
     * 顺序执行工具调用列表（复用感知重载）。
     *
     * <p>{@code reusableResults} 命中的工具（续跑时按 toolCallId）直接复用上次成功结果、
     * 推一条 {@code reused=true} 的 SUCCESS 事件、不重新执行；首跑传空 Map，行为同原方法。</p>
     */
    private List<LlmToolResult> executeToolCalls(String runId, String conversationId, Long userId,
                                                 List<LlmToolCall> toolCalls, String userQuestion,
                                                 Map<String, LlmToolResult> reusableResults) {
        List<LlmToolResult> toolResults = new ArrayList<>();
        int index = 0;
        for (LlmToolCall toolCall : toolCalls) {
            // 取消检查点：多工具调用时可在工具之间及时中止
            checkCancelled(runId, conversationId, userId);
            if (toolCall == null) {
                continue;
            }
            if (!StringUtils.hasText(toolCall.getToolName())) {
                throw new BusinessException(ErrorCode.LLM_CALL_FAILED, "大模型返回的工具名称为空");
            }

            String stepId = "tool-" + (++index);
            // 续跑复用：命中已成功结果则不重新执行，推一条说明来源的 SUCCESS 事件
            LlmToolResult reused = toolCall.getToolCallId() == null
                    ? null : reusableResults.get(toolCall.getToolCallId());
            if (reused != null) {
                publish(stepEvent(runId, conversationId, stepId, "tool", toolCall.getToolName(),
                        "SUCCESS", "复用上次成功结果", Map.of(
                                "toolName", toolCall.getToolName(),
                                "arguments", getSafeArguments(toolCall),
                                "success", true, "reused", true)), userId);
                toolResults.add(reused);
                continue;
            }

            // 工具开始事件：先推 RUNNING，让前端立即展示正在执行的工具及参数
            publish(stepEvent(runId, conversationId, stepId, "tool",
                    toolCall.getToolName(), "RUNNING", "正在执行工具", Map.of(
                            "toolName", toolCall.getToolName(),
                            "arguments", getSafeArguments(toolCall))), userId);

            AgentToolExecuteRequest executeRequest = new AgentToolExecuteRequest();
            executeRequest.setToolName(toolCall.getToolName());
            // 透传 runId/toolCallId，供工具日志按 run 归集、续跑时按 toolCallId 复用已成功结果
            executeRequest.setRunId(runId);
            executeRequest.setToolCallId(toolCall.getToolCallId());
            executeRequest.setConversationId(conversationId);
            executeRequest.setUserId(userId);
            executeRequest.setUserQuestion(userQuestion);
            // 附带 _conversationId 内部参数，供需要澄清的工具关联会话
            Map<String, Object> arguments = new HashMap<>(getSafeArguments(toolCall));
            arguments.put("_conversationId", conversationId);
            executeRequest.setParams(arguments);

            AgentToolExecuteResult executeResult = agentToolExecuteService.execute(executeRequest);
            // 工具结束事件：带成功与否、耗时、是否需要澄清等信息
            Map<String, Object> toolData = new HashMap<>();
            toolData.put("toolName", toolCall.getToolName());
            toolData.put("success", Boolean.TRUE.equals(executeResult.getSuccess()));
            toolData.put("arguments", executeResult.getArguments());
            toolData.put("costTimeMs", executeResult.getCostTimeMs());
            toolData.put("needClarification", executeResult.isNeedClarification());
            toolData.put("errorMessage", executeResult.getErrorMessage());
            publish(stepEvent(runId, conversationId, stepId, "tool",
                    toolCall.getToolName(),
                    Boolean.TRUE.equals(executeResult.getSuccess()) ? "SUCCESS" : "FAILED",
                    executeResult.getMessage(), toolData), userId, executeResult.getCostTimeMs());

            LlmToolResult toolResult = new LlmToolResult();
            toolResult.setToolCallId(toolCall.getToolCallId());
            toolResult.setToolName(toolCall.getToolName());
            toolResult.setResult(executeResult);
            toolResults.add(toolResult);
        }
        return toolResults;
    }

    /**
     * 结束一次 run：输出答案、持久化本轮回复并推送 run_completed 事件。
     *
     * 澄清场景下不做分片输出，run 以 WAITING_USER 状态结束，
     * 等待用户下一条消息通过澄清恢复分支继续。
     */
    private void finishRun(String runId, String conversationId, Long userId, AgentChatResponse response) {
        if (response.isNeedClarification()) {
            // 澄清等待：先落库（标记 needClarification），再落终态、再以 WAITING_USER 收尾
            agentConversationService.completeTurn(userId, response.getConversationId(), response.getAnswer(),
                    response.getSources(), true);
            runService.safeMarkWaitingUser(runId);
            publish(runEvent(runId, conversationId, "run_completed", "本轮已结束", "WAITING_USER"), userId);
            return;
        }

        // 正常结束：先把答案分片推送完，再落库、再落终态、再发 run_completed
        streamAnswer(runId, conversationId, userId, response);
        agentConversationService.completeTurn(userId, response.getConversationId(), response.getAnswer(),
                response.getSources(), false);
        runService.safeMarkCompleted(runId);
        publish(runEvent(runId, conversationId, "run_completed", "本轮已结束", "SUCCESS"), userId);
    }

    /**
     * 把最终答案按固定长度分片依次推送（answer_delta），
     * 最后再推一条包含完整答案的 answer_completed 事件兜底。
     */
    private void streamAnswer(String runId, String conversationId, Long userId, AgentChatResponse response) {
        long answerStartedAt = System.nanoTime();
        String answer = response.getAnswer() == null ? "" : response.getAnswer();
        // 先推 answer 步骤的 RUNNING 事件，附带来源等元信息
        publish(stepEvent(runId, conversationId, "answer", "answer", "输出答案", "RUNNING",
                "正在输出最终回答", Map.of(
                        "conversationId", response.getConversationId(),
                        "needClarification", false,
                        "sources", response.getSources())), userId);

        // 空答案无需分片，直接推完成事件
        if (answer.isBlank()) {
            long costTimeMs = elapsedMillis(answerStartedAt);
            publish(answerCompletedEvent(runId, conversationId, response, costTimeMs), userId);
            publishAnswerStepCompleted(runId, conversationId, userId, costTimeMs);
            return;
        }

        for (int start = 0; start < answer.length(); start += ANSWER_CHUNK_SIZE) {
            // 取消检查点：分片输出过程中也允许中止
            checkCancelled(runId, conversationId, userId);
            int end = Math.min(start + ANSWER_CHUNK_SIZE, answer.length());
            String delta = answer.substring(start, end);
            publish(answerDeltaEvent(runId, conversationId, response.getConversationId(), delta), userId);
        }

        // 完成事件携带完整答案，前端即使漏收 delta 也能据此纠偏
        long costTimeMs = elapsedMillis(answerStartedAt);
        publish(answerCompletedEvent(runId, conversationId, response, costTimeMs), userId);
        publishAnswerStepCompleted(runId, conversationId, userId, costTimeMs);
    }

    /**
     * 答案输出完成后补发一条 answer 步骤的 SUCCESS 事件。
     *
     * <p>answer_completed 事件用于更新回答气泡，但 eventType 非 step、前端不会更新步骤卡片，
     * 导致"输出答案"卡片停在 RUNNING 且无耗时。此处补一条同 stepId 的 step SUCCESS 事件，
     * 让前端按 stepId 归并后把卡片置为 SUCCESS 并显示耗时。</p>
     */
    private void publishAnswerStepCompleted(String runId, String conversationId, Long userId, long costTimeMs) {
        publish(stepEvent(runId, conversationId, "answer", "answer", "输出答案", "SUCCESS",
                "最终回答输出完成", null, costTimeMs), userId);
    }

    /**
     * 取消检查点：发现取消标记时推送 CANCELLED 事件，
     * 并抛出特定 BusinessException 中断执行流（由 processRun 统一收尾）。
     */
    private void checkCancelled(String runId, String conversationId, Long userId) {
        if (streamRegistry.isCancelRequested(runId)) {
            publish(stepEvent(runId, conversationId, "cancel", "lifecycle", "已取消",
                    "CANCELLED", "本次流式会话已取消", null), userId);
            // 抛专用取消信号，由 processRun 识别后按 CANCELLED 收尾（替代原“错误码+中文串”判定）
            throw new RunCancelledException();
        }
    }

    /**
     * 重连时补发指定游标之后的历史事件。
     *
     * run 仍在执行时做第二轮补查：第一轮补发期间可能又产生了新事件，
     * 用推进后的游标再查一次，缩小“重放结束”到“实时推送接管”之间的缝隙。
     */
    private void sendReplay(SseEmitter emitter, String runId, long afterEventId) {
        long cursor = afterEventId;
        for (AgentStreamEvent event : stepService.replay(runId, afterEventId)) {
            sendEvent(emitter, event);
            // 记录已补发的最大 eventId，作为第二轮补查的起点
            cursor = Math.max(cursor, event.getEventId() == null ? cursor : event.getEventId());
        }
        if (streamRegistry.isActive(runId)) {
            // 第二轮补查：兜住第一轮重放期间新落库的事件
            for (AgentStreamEvent event : stepService.replay(runId, cursor)) {
                sendEvent(emitter, event);
            }
        }
    }

    /** 把单条事件写入 SSE 连接，id 字段即 eventId，供浏览器断线重连时回传。 */
    private void sendEvent(SseEmitter emitter, AgentStreamEvent event) {
        try {
            emitter.send(SseEmitter.event()
                    .id(String.valueOf(event.getEventId()))
                    .name(event.getEventType())
                    .data(event));
        } catch (IOException exception) {
            throw new IllegalStateException("发送 SSE 重放事件失败", exception);
        }
    }

    /** 发布事件：交给 stepService 落库、分配 eventId 并推送给在线 emitter。 */
    private AgentStreamEvent publish(AgentStreamEvent event, Long userId) {
        return stepService.publish(event, userId);
    }

    /** 发布事件并附带步骤耗时（毫秒）。 */
    private AgentStreamEvent publish(AgentStreamEvent event, Long userId, Long costTimeMs) {
        event.setCostTimeMs(costTimeMs);
        return stepService.publish(event, userId);
    }

    /** 构造生命周期事件（run_started / run_completed）。 */
    private AgentStreamEvent runEvent(String runId, String conversationId,
                                      String eventType, String message, String status) {
        AgentStreamEvent event = baseEvent(runId, conversationId, eventType);
        event.setStepType("lifecycle");
        event.setTitle("对话生命周期");
        event.setStatus(status);
        event.setMessage(message);
        event.getData().put("runId", runId);
        event.getData().put("conversationId", conversationId);
        return event;
    }

    /** 构造错误事件（error），data 中携带业务错误码。 */
    private AgentStreamEvent errorEvent(String runId, String conversationId,
                                        String errorCode, String message) {
        AgentStreamEvent event = baseEvent(runId, conversationId, "error");
        event.setStepType("error");
        event.setTitle("执行失败");
        event.setStatus("FAILED");
        event.setMessage(message);
        event.getData().put("code", errorCode);
        return event;
    }

    /** 构造答案分片事件（answer_delta），message 与 data.delta 均为本片文本。 */
    private AgentStreamEvent answerDeltaEvent(String runId, String conversationId,
                                              String responseConversationId, String delta) {
        AgentStreamEvent event = baseEvent(runId, conversationId, "answer_delta");
        event.setStepId("answer");
        event.setStepType("answer");
        event.setTitle("输出答案");
        event.setStatus("RUNNING");
        event.setMessage(delta);
        event.getData().put("delta", delta);
        event.getData().put("conversationId", responseConversationId);
        return event;
    }

    /** 构造答案完成事件（answer_completed），携带完整答案与来源、候选项等信息。 */
    private AgentStreamEvent answerCompletedEvent(String runId, String conversationId,
                                                  AgentChatResponse response, Long costTimeMs) {
        AgentStreamEvent event = baseEvent(runId, conversationId, "answer_completed");
        event.setStepId("answer");
        event.setStepType("answer");
        event.setTitle("输出答案");
        event.setStatus("SUCCESS");
        event.setMessage("最终回答输出完成");
        event.setCostTimeMs(costTimeMs);
        event.getData().put("answer", response.getAnswer());
        event.getData().put("conversationId", response.getConversationId());
        event.getData().put("needClarification", response.isNeedClarification());
        event.getData().put("sources", response.getSources());
        event.getData().put("candidates", response.getCandidates());
        return event;
    }

    /** 构造步骤事件（step），不带耗时的重载。 */
    private AgentStreamEvent stepEvent(String runId, String conversationId,
                                       String stepId, String stepType, String title,
                                       String status, String message, Map<String, Object> data) {
        return stepEvent(runId, conversationId, stepId, stepType, title, status, message, data, null);
    }

    /** 构造步骤事件（step）：同一 stepId 的 RUNNING/SUCCESS 事件在前端归并为一个步骤。 */
    private AgentStreamEvent stepEvent(String runId, String conversationId,
                                       String stepId, String stepType, String title,
                                       String status, String message, Map<String, Object> data,
                                       Long costTimeMs) {
        AgentStreamEvent event = baseEvent(runId, conversationId, "step");
        event.setStepId(stepId);
        event.setStepType(stepType);
        event.setTitle(title);
        event.setStatus(status);
        event.setMessage(message);
        event.setCostTimeMs(costTimeMs);
        if (data != null) {
            event.getData().putAll(data);
        }
        return event;
    }

    /** 构造所有事件的公共骨架（runId / conversationId / eventType）。 */
    private AgentStreamEvent baseEvent(String runId, String conversationId, String eventType) {
        AgentStreamEvent event = new AgentStreamEvent();
        event.setRunId(runId);
        event.setConversationId(conversationId);
        event.setEventType(eventType);
        return event;
    }

    /** 获取安全的工具参数：大模型未传参数时返回空 Map，避免空指针。 */
    private Map<String, Object> getSafeArguments(LlmToolCall toolCall) {
        if (toolCall.getArguments() == null) {
            return Map.of();
        }
        return toolCall.getArguments();
    }

    /**
     * 从工具结果中提取澄清请求。
     *
     * 任一工具标记 needClarification 时，返回带候选项的澄清响应；
     * 否则返回 null，走正常总结流程。
     */
    private AgentChatResponse findClarification(List<LlmToolResult> toolResults, String conversationId) {
        for (LlmToolResult toolResult : toolResults) {
            if (toolResult.getResult() instanceof AgentToolExecuteResult execution
                    && execution.isNeedClarification()
                    && execution.getResult() instanceof StockQueryResultDTO data) {
                String id = StringUtils.hasText(data.getConversationId())
                        ? data.getConversationId() : conversationId;
                return response(data.getMessage(), id, true, data.getCandidates(), List.of());
            }
        }
        return null;
    }

    /** 从工具结果中汇总知识库引用来源，供前端展示答案出处。 */
    private List<KnowledgeSourceDTO> extractKnowledgeSources(List<LlmToolResult> toolResults) {
        List<KnowledgeSourceDTO> sources = new ArrayList<>();
        for (LlmToolResult toolResult : toolResults) {
            Object result = toolResult.getResult();
            // 工具结果可能被 AgentToolExecuteResult 包了一层，先取出业务数据
            if (result instanceof AgentToolExecuteResult execution) {
                result = execution.getResult();
            }
            if (result instanceof KnowledgeSearchResult knowledgeResult
                    && knowledgeResult.getSources() != null) {
                sources.addAll(knowledgeResult.getSources());
            }
        }
        return List.copyOf(sources);
    }

    /** 组装统一的对话响应对象，候选项/来源为空时兜底为空列表。 */
    private AgentChatResponse response(String answer, String conversationId, boolean needClarification,
                                       List<VegetableAliasDTO> candidates, List<KnowledgeSourceDTO> sources) {
        AgentChatResponse response = new AgentChatResponse();
        response.setAnswer(answer);
        response.setConversationId(conversationId);
        response.setNeedClarification(needClarification);
        response.setCandidates(candidates == null ? List.of() : candidates);
        response.setSources(sources == null ? List.of() : sources);
        return response;
    }

    /** 判断用户消息是否为放弃澄清的取消口令。 */
    private boolean isCancelMessage(String message) {
        return List.of("取消", "算了", "不用了").contains(message.trim());
    }

    /** 校验用户请求：请求体和消息内容均不能为空。 */
    private void validateRequest(AgentChatRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求不能为空");
        }
        if (!StringUtils.hasText(request.getMessage())) {
            throw new IllegalArgumentException("用户消息不能为空");
        }
    }

    /** 计算从指定纳秒时间点到当前的耗时（毫秒）。 */
    private long elapsedMillis(long startedAtNanos) {
        return (System.nanoTime() - startedAtNanos) / 1_000_000L;
    }

    /**
     * 解析重连的事件游标。
     *
     * 优先使用显式的 afterEventId 参数，其次解析浏览器自动携带的
     * Last-Event-ID 请求头；两者都没有时从头（0）开始重放。
     */
    private long resolveCursor(String lastEventIdHeader, Long afterEventId) {
        if (afterEventId != null && afterEventId >= 0) {
            return afterEventId;
        }
        if (!StringUtils.hasText(lastEventIdHeader)) {
            return 0L;
        }
        try {
            return Long.parseLong(lastEventIdHeader);
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "Last-Event-ID 格式不正确");
        }
    }
}