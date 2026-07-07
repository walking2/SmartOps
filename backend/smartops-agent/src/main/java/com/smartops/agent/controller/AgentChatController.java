package com.smartops.agent.controller;

import com.smartops.agent.common.ApiResponse;
import com.smartops.agent.dto.AgentChatMessageDTO;
import com.smartops.agent.dto.AgentChatRequest;
import com.smartops.agent.dto.AgentChatResponse;
import com.smartops.agent.dto.AgentSessionSummaryDTO;
import com.smartops.agent.security.CurrentUserService;
import com.smartops.agent.service.AgentChatService;
import com.smartops.agent.service.AgentChatStreamService;
import com.smartops.agent.service.AgentConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * Agent 对话接口入口。
 *
 * 提供两种对话方式：
 * 1. /chat：同步阻塞式问答，一次性返回完整回答。
 * 2. /chat/stream 系列：SSE 流式问答，由 stream（发起）/ reconnect（断线重连）/ cancel（取消）
 *    三个接口围绕同一个 runId 协作完成一次流式会话的完整生命周期。
 */
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentChatController {

    /** Agent 同步对话核心服务（LLM 判断 + 工具调用 + 总结）。 */
    private final AgentChatService agentChatService;

    /** Agent 流式对话服务，负责 SSE 推送、事件缓存、断线重连与取消。 */
    private final AgentChatStreamService agentChatStreamService;

    /** 会话持久化服务：会话列表、历史消息、软删除。 */
    private final AgentConversationService agentConversationService;

    /** 当前登录用户服务：会话相关接口按登录用户隔离数据。 */
    private final CurrentUserService currentUserService;

    /**
     * 同步对话接口。
     *
     * 阻塞等待 Agent 完成全部推理和工具调用后，一次性返回最终回答。
     *
     * @param request 用户问题请求体（含消息内容和可选会话 ID）
     * @return Agent 最终回答
     */
    @PostMapping("/chat")
    public ApiResponse<AgentChatResponse> chat(@RequestBody AgentChatRequest request) {
        return ApiResponse.success(agentChatService.chat(request));
    }

    /**
     * 发起流式对话（SSE）。
     *
     * 后端创建一次流式运行（runId），推理过程中的 token、工具调用进度等
     * 以 Server-Sent Events 逐条推送给前端。若连接中断，
     * 前端可携带 runId 调用下方 reconnectStream 续传，无需重新提问。
     *
     * @param request 用户问题请求体
     * @return SSE 事件流发射器
     */
    @PostMapping(path = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(@RequestBody AgentChatRequest request) {
        return agentChatStreamService.startStream(request);
    }

    /**
     * 流式对话断线重连接口。
     *
     * 前端在 SSE 连接意外断开后，凭 startStream 返回的 runId 重新建立连接；
     * 通过 Last-Event-ID 请求头（浏览器 EventSource 自动携带）或
     * afterEventId 查询参数指定已收到的最后事件位置，服务端从该位置之后补发事件，避免内容丢失或重复。
     *
     * @param runId       流式运行 ID，标识要恢复的那次对话
     * @param lastEventId 浏览器自动携带的最后事件 ID（优先级依服务端实现）
     * @param afterEventId 手动指定的事件位置，补发该 ID 之后的事件
     * @return 续传的 SSE 事件流发射器
     */
    @GetMapping(path = "/chat/stream/{runId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter reconnectStream(@PathVariable String runId,
                                      @RequestHeader(name = "Last-Event-ID", required = false) String lastEventId,
                                      @RequestParam(name = "afterEventId", required = false) Long afterEventId) {
        return agentChatStreamService.reconnect(runId, lastEventId, afterEventId);
    }

    /**
     * 取消进行中的流式对话。
     *
     * 用户主动停止生成时调用；服务端对指定 runId 标记取消，
     * 推理循环会在下一个检查点终止并关闭对应 SSE 连接。
     *
     * @param runId 要取消的流式运行 ID
     * @return runId 及取消请求是否被受理（false 表示该运行不存在或已结束）
     */
    @PostMapping("/chat/stream/{runId}/cancel")
    public ApiResponse<Map<String, Object>> cancelStream(@PathVariable String runId) {
        return ApiResponse.success(Map.of(
                "runId", runId,
                "cancelRequested", agentChatStreamService.cancel(runId)
        ));
    }

    /**
     * 续跑一次失败的流式对话。
     *
     * 与 reconnect 的区别：reconnect 只重放/挂接仍在执行的 run；resume 针对已 FAILED
     * （含服务重启中断）的 run，从断点阶段重新驱动编排，新事件继续追加到同一 runId 下，
     * 前端可沿用原有 SSE 消费逻辑接收。不满足续跑条件（不存在/越权/仍在执行/终态）时
     * 抛业务异常，由全局异常处理返回错误体。
     *
     * @param runId 要续跑的流式运行 ID
     * @return 续跑的 SSE 事件流发射器
     */
    @PostMapping(path = "/chat/stream/{runId}/resume", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter resumeStream(@PathVariable String runId) {
        return agentChatStreamService.resumeStream(runId);
    }

    /**
     * 列出当前登录用户的历史会话（未删除，按最后活动时间倒序，最多 50 个）。
     *
     * @return 会话摘要列表
     */
    @GetMapping("/sessions")
    public ApiResponse<List<AgentSessionSummaryDTO>> listSessions() {
        return ApiResponse.success(agentConversationService.listSessions(currentUserService.getUserId()));
    }

    /**
     * 查询某会话的历史问答消息（含知识来源），供前端切换会话时回放。
     *
     * @param sessionId 会话 ID
     * @return 按时间正序的历史消息列表
     */
    @GetMapping("/sessions/{sessionId}/messages")
    public ApiResponse<List<AgentChatMessageDTO>> getSessionHistory(@PathVariable String sessionId) {
        return ApiResponse.success(
                agentConversationService.getSessionHistory(currentUserService.getUserId(), sessionId));
    }

    /**
     * 软删除会话（状态置 DELETED，从列表中隐藏；消息记录保留）。
     *
     * @param sessionId 会话 ID
     * @return sessionId 及删除结果
     */
    @DeleteMapping("/sessions/{sessionId}")
    public ApiResponse<Map<String, Object>> deleteSession(@PathVariable String sessionId) {
        agentConversationService.deleteSession(currentUserService.getUserId(), sessionId);
        return ApiResponse.success(Map.of("sessionId", sessionId, "deleted", true));
    }
}
