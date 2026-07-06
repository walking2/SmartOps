package com.smartops.agent.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 流式对话的 SSE 事件体（响应体），由 AgentChatStreamService 逐条推送给前端，
 * 用于展示一次运行（run）的生命周期、执行步骤和答案增量。
 */
@Data
@NoArgsConstructor
public class AgentStreamEvent {
    /** 事件序号，同一次 run 内单调递增，用于前端断线重连时补发 */
    private Long eventId;
    /** 事件产生时间戳（毫秒） */
    private Long timestamp;
    /** 本次运行的 run ID，一次提问对应一次 run */
    private String runId;
    /** 所属对话 ID */
    private String conversationId;
    /**
     * 事件类型，可取值：
     * run_started：本轮运行开始
     * step：执行步骤状态变化（意图识别/工具调用/总结等）
     * answer_delta：最终答案的增量文本片段
     * answer_completed：最终答案输出完成
     * run_completed：本轮运行结束
     * error：运行出错
     */
    private String eventType;
    /** 步骤 ID，例如 llm-routing、llm-summary、answer，或工具调用的步骤标识 */
    private String stepId;
    /** 步骤类型，可取值：lifecycle（生命周期）、llm（大模型）、tool（工具调用）、clarification（等待用户确认）、answer（输出答案）、error（错误） */
    private String stepType;
    /** 步骤标题，展示给前端，例如“意图识别”“总结结果” */
    private String title;
    /** 步骤/运行状态，可取值：RUNNING（进行中）、SUCCESS（成功）、FAILED（失败）、WAITING_USER（等待用户确认）、CANCELLED（已取消） */
    private String status;
    /** 事件说明文字或答案增量内容 */
    private String message;
    /** 该步骤耗时（毫秒），未统计时为空 */
    private Long costTimeMs;
    /** 事件附加数据，例如工具入参、候选列表等 */
    private Map<String, Object> data = new LinkedHashMap<>();
}
