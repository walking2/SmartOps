package com.smartops.agent.deepseek.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * DeepSeek /chat/completions 响应体映射（OpenAI 兼容格式）。
 * 只声明本系统用到的字段，未知字段一律忽略。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeepSeekChatCompletionResponse {

    /** 本次请求的唯一 ID。 */
    private String id;

    /** 对象类型，固定为 chat.completion。 */
    private String object;

    /** 响应创建时间（Unix 秒级时间戳）。 */
    private Long created;

    /** 实际执行推理的模型名。 */
    private String model;

    /** 候选回复列表，通常只有一个元素。 */
    private List<Choice> choices;

    /** 单条候选回复。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Choice {

        /** 候选序号，从 0 开始。 */
        private Integer index;

        /** 大模型生成的消息。 */
        private Message message;

        /** 结束原因：stop=正常结束，tool_calls=请求调用工具，length=达到长度上限。 */
        @JsonProperty("finish_reason")
        private String finishReason;
    }

    /** 大模型返回的消息体。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Message {

        /** 消息角色，固定为 assistant。 */
        private String role;

        /** 自然语言回复内容；请求工具调用时可能为 null。 */
        private String content;

        /** 大模型请求的工具调用列表，不需要调用工具时为 null。 */
        @JsonProperty("tool_calls")
        private List<ToolCall> toolCalls;
    }

    /** 单个工具调用请求。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ToolCall {

        /** 工具调用 ID，回传工具结果时用于关联 tool_call_id。 */
        private String id;

        /** 调用类型，固定为 function。 */
        private String type;

        /** 要调用的函数信息。 */
        private Function function;
    }

    /** 工具调用中的函数名和参数。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Function {

        /** 工具名称，对应注册时的 function.name。 */
        private String name;

        /**
         * arguments 是 JSON 字符串。
         * 例如：
         * "{\"vegetableName\":\"西红柿\"}"
         */
        private String arguments;
    }
}