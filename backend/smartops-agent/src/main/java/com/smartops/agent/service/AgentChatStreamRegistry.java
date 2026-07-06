package com.smartops.agent.service;

import com.smartops.agent.dto.AgentStreamEvent;
import lombok.Getter;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 流式 run 内存注册器。
 *
 * 在流式链路中的位置：{@link AgentChatStreamService} 创建 run 时把编排任务
 * 交给本组件异步执行；{@link AgentChatStepService} 落库后通过本组件把事件
 * 广播给该 run 当前挂接的所有 SSE 连接。
 *
 * 核心职责：
 * 1. 维护 runId → RunState 的内存映射（emitter 列表、取消标记、完成标记）。
 * 2. 把编排任务提交到独立线程池执行，run 结束后自动清理注册信息。
 * 3. 支持同一 run 挂接多个 emitter（初始连接 + 断线重连的新连接）。
 *
 * 并发语义：
 * - runs 使用 ConcurrentHashMap，createRun 通过 putIfAbsent 保证 runId 唯一；
 * - emitter 列表使用 CopyOnWriteArrayList，遍历推送与增删互不阻塞；
 * - 取消/完成标记使用 AtomicBoolean，执行线程与请求线程之间可见。
 *
 * 注意：状态只存在于当前进程内存中，服务重启后活跃 run 全部丢失，
 * 历史事件的重放依赖数据库（AgentChatStepService）。
 */
@Component
public class AgentChatStreamRegistry {
    /** 执行流式编排任务的异步线程池（配置名 agentStreamTaskExecutor）。 */
    private final AsyncTaskExecutor taskExecutor;
    /** 活跃 run 注册表：runId → 运行状态，run 结束后移除。 */
    private final Map<String, RunState> runs = new ConcurrentHashMap<>();

    public AgentChatStreamRegistry(AsyncTaskExecutor agentStreamTaskExecutor) {
        this.taskExecutor = agentStreamTaskExecutor;
    }

    /**
     * 创建一个新的流式 run 并异步执行编排任务。
     *
     * @param runId          run 唯一标识（重复创建会抛 IllegalStateException）
     * @param conversationId 所属会话 ID
     * @param userId         发起用户 ID
     * @param task           流式编排逻辑（在线程池中异步执行）
     * @return 首个挂接到该 run 的 SseEmitter，直接返回给发起请求的客户端
     */
    public SseEmitter createRun(String runId, String conversationId, Long userId, Runnable task) {
        RunState state = new RunState(runId, conversationId, userId);
        // putIfAbsent 保证并发下同一 runId 只能注册一次
        RunState existing = runs.putIfAbsent(runId, state);
        if (existing != null) {
            throw new IllegalStateException("Run already exists: " + runId);
        }

        // 必须先挂接 emitter 再提交任务，否则任务开始推送时可能没有接收方
        SseEmitter emitter = attachEmitter(runId);
        Future<?> future = taskExecutor.submit(() -> {
            try {
                task.run();
            } finally {
                // 无论正常结束还是异常，都要收尾并清理注册信息
                markCompleted(runId);
            }
        });
        state.setFuture(future);
        return emitter;
    }

    /**
     * 为指定 run 挂接一个新的 SseEmitter（初始连接和断线重连都走这里）。
     *
     * @param runId run 标识
     * @return 新建并注册好回调的 emitter；run 不存在（已结束被清理）时返回 null
     */
    public SseEmitter attachEmitter(String runId) {
        RunState state = runs.get(runId);
        if (state == null) {
            return null;
        }

        // 超时时间 0 表示不超时，连接生命周期由 run 结束时统一关闭
        SseEmitter emitter = new SseEmitter(0L);
        state.getEmitters().add(emitter);
        // 连接完成/超时/出错时自动从列表移除，避免向失效连接推送
        emitter.onCompletion(() -> state.getEmitters().remove(emitter));
        emitter.onTimeout(() -> {
            emitter.complete();
            state.getEmitters().remove(emitter);
        });
        emitter.onError(error -> state.getEmitters().remove(emitter));
        return emitter;
    }

    /**
     * 把事件广播给该 run 当前挂接的所有 SSE 连接。
     *
     * run 已结束被清理时静默忽略（事件已由 AgentChatStepService 落库，
     * 客户端可通过重连回放拿到）。
     *
     * @param runId run 标识
     * @param event 待推送的事件（eventId 作为 SSE 的 id 字段）
     */
    public void publish(String runId, AgentStreamEvent event) {
        RunState state = runs.get(runId);
        if (state == null) {
            return;
        }

        // CopyOnWriteArrayList 遍历基于快照，推送过程中增删 emitter 不会抛并发异常
        for (SseEmitter emitter : state.getEmitters()) {
            try {
                emitter.send(SseEmitter.event()
                        .id(String.valueOf(event.getEventId()))
                        .name(event.getEventType())
                        .data(event));
            } catch (IOException exception) {
                // 单个连接写失败只淘汰该连接，不影响其他连接继续接收
                emitter.completeWithError(exception);
                state.getEmitters().remove(emitter);
            }
        }
    }

    /**
     * 请求取消指定 run（协作式取消：只打标记，不中断线程）。
     *
     * 执行线程会在下一个取消检查点读取该标记并主动中止。
     *
     * @param runId run 标识
     * @return true 表示标记成功；false 表示 run 不存在或已结束
     */
    public boolean requestCancel(String runId) {
        RunState state = runs.get(runId);
        if (state == null) {
            return false;
        }
        state.getCancelRequested().set(true);
        return true;
    }

    /**
     * 查询指定 run 是否已被请求取消（供执行线程在检查点轮询）。
     *
     * @param runId run 标识
     * @return true 表示已有取消请求
     */
    public boolean isCancelRequested(String runId) {
        RunState state = runs.get(runId);
        return state != null && state.getCancelRequested().get();
    }

    /**
     * 查询指定 run 是否仍在执行中。
     *
     * @param runId run 标识
     * @return true 表示 run 存在且尚未完成
     */
    public boolean isActive(String runId) {
        RunState state = runs.get(runId);
        return state != null && !state.getCompleted().get();
    }

    /**
     * 关闭指定 run 的所有 SSE 连接并清空 emitter 列表。
     *
     * @param runId run 标识
     */
    public void completeEmitters(String runId) {
        RunState state = runs.get(runId);
        if (state == null) {
            return;
        }
        for (SseEmitter emitter : state.getEmitters()) {
            emitter.complete();
        }
        state.getEmitters().clear();
    }

    /**
     * run 结束时的收尾（由执行线程在 finally 中调用）：
     * 置完成标记 → 关闭所有连接 → 从注册表移除，防止内存泄漏。
     */
    private void markCompleted(String runId) {
        RunState state = runs.get(runId);
        if (state == null) {
            return;
        }
        state.getCompleted().set(true);
        completeEmitters(runId);
        runs.remove(runId);
    }

    /**
     * 单个流式 run 的内存状态。
     *
     * 会被请求线程（挂接/取消）和执行线程（推送/收尾）同时访问，
     * 因此所有可变成员均使用并发安全类型。
     */
    @Getter
    private static final class RunState {
        private final String runId;
        private final String conversationId;
        private final Long userId;
        /** 当前挂接的 SSE 连接列表（写时复制，读多写少场景）。 */
        private final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
        /** 取消标记：请求线程置位，执行线程在检查点读取。 */
        private final AtomicBoolean cancelRequested = new AtomicBoolean(false);
        /** 完成标记：执行线程收尾时置位。 */
        private final AtomicBoolean completed = new AtomicBoolean(false);
        /** 编排任务的 Future 句柄（volatile 保证跨线程可见）。 */
        private volatile Future<?> future;

        private RunState(String runId, String conversationId, Long userId) {
            this.runId = runId;
            this.conversationId = conversationId;
            this.userId = userId;
        }

        private void setFuture(Future<?> future) {
            this.future = future;
        }
    }
}
