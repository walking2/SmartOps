package com.smartops.agent.dto;

/**
 * A previous user or assistant message supplied to the language model.
 * 多轮对话中的一条历史消息，作为上下文回传给大模型（Agent 对话链路的中间结构）。
 *
 * @param role    消息角色，可取值：user（用户）、assistant（助手/大模型）
 * @param content 消息文本内容
 */
public record ConversationMessage(String role, String content) {
}
