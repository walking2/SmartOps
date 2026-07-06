package com.smartops.agent.deepseek;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolParam;
import com.smartops.agent.agent.client.LlmClient;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import com.smartops.agent.deepseek.DeepSeekProperties;
import com.smartops.agent.deepseek.dto.DeepSeekChatCompletionResponse;
import com.smartops.agent.deepseek.dto.LlmToolResult;
import com.smartops.agent.dto.LlmChatResponse;
import com.smartops.agent.dto.ConversationMessage;
import com.smartops.agent.dto.LlmToolCall;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.*;

/**
 * DeepSeek 大模型客户端，通过 OpenAI 兼容的 /chat/completions 接口
 * 实现工具调用判断（Function Call）与工具结果总结两次调用。
 */
@Slf4j
@Component
public class DeepSeekLlmClient implements LlmClient {
    /**
     * DeepSeek OpenAI 兼容接口路径。
     *
     * 完整地址：
     * https://api.deepseek.com/chat/completions
     */

    private static final String CHAT_COMPLETIONS_PATH = "/chat/completions";

    /** DeepSeek 接入配置：地址、API Key、模型名、温度。 */
    private final DeepSeekProperties deepSeekProperties;

    /**
     * JSON 工具类。
     *
     * 作用：
     * 1. 把 Java 对象转 JSON 字符串。
     * 2. 把 DeepSeek 返回的 arguments JSON 字符串转 Map。
     */
    private final ObjectMapper objectMapper;

    /** 指向 DeepSeek 服务的 HTTP 客户端，默认携带 JSON 与鉴权头。 */
    private final RestClient restClient;

    /**
     * 构造客户端，按配置初始化 RestClient 并预置 Bearer 鉴权头。
     *
     * @param deepSeekProperties DeepSeek 接入配置
     * @param objectMapper       Spring 容器中的 JSON 工具
     */
    public DeepSeekLlmClient(DeepSeekProperties deepSeekProperties, ObjectMapper objectMapper) {
        this.deepSeekProperties = deepSeekProperties;
        this.objectMapper = objectMapper;

        this.restClient = RestClient.builder()
                .baseUrl(deepSeekProperties.getBaseUrl())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + deepSeekProperties.getApiKey())
                .build();
    }

    /**
     * 第一次调用 DeepSeek。
     *
     * 作用：
     * 让 DeepSeek 判断用户问题是否需要调用工具。
     *
     * @param userMessage 用户问题
     * @param tools 当前系统可用工具
     * @return 大模型响应，可能包含多个工具调用
     */
    @Override
    public LlmChatResponse chatWithTools(String userMessage, List<AgentToolDefinition> tools) {
        return chatWithTools(userMessage, List.of(), tools);
    }

    /**
     * 带多轮历史的第一次调用，让 DeepSeek 判断是否需要调用工具。
     *
     * @param userMessage 用户问题
     * @param history 多轮对话历史（只保留 user / assistant 消息）
     * @param tools 当前系统可用工具
     * @return 大模型响应，可能包含多个工具调用
     */
    @Override
    public LlmChatResponse chatWithTools(String userMessage, List<ConversationMessage> history,
                                         List<AgentToolDefinition> tools) {
        validateConfig();

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", deepSeekProperties.getModel());
        requestBody.put("temperature", deepSeekProperties.getTemperature());
        requestBody.put("stream", false);

        /*
         * 当前先关闭 thinking mode。
         * 对工具调用来说，非思考模式更直接、更稳定。
         */
        requestBody.put("thinking", Map.of("type", "disabled"));

        requestBody.put("messages", buildFirstMessages(userMessage, history));

        if (tools != null && !tools.isEmpty()) {
            requestBody.put("tools", buildDeepSeekTools(tools));
            requestBody.put("tool_choice", "auto");
        }

        DeepSeekChatCompletionResponse response = postChatCompletion(requestBody);

        DeepSeekChatCompletionResponse.Message message = getFirstMessage(response);

        // 没有 tool_calls 说明大模型选择直接回答，不需要走工具链路。
        if (message.getToolCalls() == null || message.getToolCalls().isEmpty()) {
            return new LlmChatResponse(false, null, message.getContent());
        }

        /*
         * 解析 DeepSeek 返回的多个 tool_calls。
         */
        List<LlmToolCall> toolCalls = parseToolCalls(message.getToolCalls());


        return new LlmChatResponse(true, toolCalls, null);
    }
    /**
     * 解析 DeepSeek 返回的多个 tool_calls。
     *
     * @param deepSeekToolCalls DeepSeek 原始 tool_calls
     * @return 系统内部工具调用列表
     */
    private List<LlmToolCall> parseToolCalls(List<DeepSeekChatCompletionResponse.ToolCall> deepSeekToolCalls) {
        List<LlmToolCall> toolCalls = new ArrayList<>();

        for (DeepSeekChatCompletionResponse.ToolCall deepSeekToolCall : deepSeekToolCalls) {
            if (deepSeekToolCall.getFunction() == null) {
                throw llmFailure("DeepSeek 返回了不完整的工具调用");
            }

            String toolCallId = deepSeekToolCall.getId();
            String toolName = deepSeekToolCall.getFunction().getName();
            String argumentsJson = deepSeekToolCall.getFunction().getArguments();

            if (toolCallId == null || toolCallId.isBlank()) {
                throw llmFailure("DeepSeek 返回的工具调用 ID 为空");
            }

            if (toolName == null || toolName.isBlank()) {
                throw llmFailure("DeepSeek 返回的工具名称为空");
            }

            Map<String, Object> arguments = parseArguments(argumentsJson);

            LlmToolCall llmToolCall = new LlmToolCall();
            llmToolCall.setToolCallId(toolCallId);
            llmToolCall.setToolName(toolName);
            llmToolCall.setArguments(arguments);

            toolCalls.add(llmToolCall);
        }

        return toolCalls;
    }
    /**
     * 第二次调用 DeepSeek，把工具执行结果交回给大模型生成最终回答。
     *
     * @param userMessage 用户原始问题
     * @param toolCall 第一次调用返回的工具调用列表
     * @param toolResult 后端执行后的工具结果列表
     * @return 大模型总结后的自然语言回答
     */
    @Override
    public String summarizeToolResult(String userMessage, List<LlmToolCall> toolCall, List<LlmToolResult> toolResult) {
        return summarizeToolResult(userMessage, List.of(), toolCall, toolResult);
    }

    /**
     * 带多轮历史的第二次调用，根据工具结果生成最终回答。
     *
     * @param userMessage 用户原始问题
     * @param history 多轮对话历史
     * @param toolCall 第一次调用返回的工具调用列表
     * @param toolResult 后端执行后的工具结果列表
     * @return 大模型总结后的自然语言回答
     */
    @Override
    public String summarizeToolResult(String userMessage, List<ConversationMessage> history,
                                      List<LlmToolCall> toolCall, List<LlmToolResult> toolResult) {
        validateConfig();

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", deepSeekProperties.getModel());
        requestBody.put("temperature", deepSeekProperties.getTemperature());
        requestBody.put("stream", false);
        requestBody.put("thinking", Map.of("type", "disabled"));
        requestBody.put("messages", buildSecondMessages(userMessage, history, toolCall, toolResult));

        DeepSeekChatCompletionResponse response = postChatCompletion(requestBody);

        DeepSeekChatCompletionResponse.Message message = getFirstMessage(response);

        return message.getContent();
    }

    /**
     * 执行一次 /chat/completions POST 请求，统一记录耗时并做异常收敛。
     *
     * @param requestBody 完整请求体
     * @return DeepSeek 响应
     */
    private DeepSeekChatCompletionResponse postChatCompletion(Map<String, Object> requestBody) {
        long startTime = System.nanoTime();
        try {
            // 只记录结构摘要，不输出用户消息、工具参数或经营数据。
            int messageCount = requestBody.get("messages") instanceof Collection<?> messages
                    ? messages.size() : 0;
            int toolCount = requestBody.get("tools") instanceof Collection<?> tools
                    ? tools.size() : 0;
            log.debug("开始调用 DeepSeek，messageCount={}，toolCount={}", messageCount, toolCount);

            DeepSeekChatCompletionResponse response = restClient.post()
                    .uri(CHAT_COMPLETIONS_PATH)
                    .body(requestBody)
                    .retrieve()
                    .body(DeepSeekChatCompletionResponse.class);

            int choiceCount = response == null || response.getChoices() == null
                    ? 0 : response.getChoices().size();
            long costTimeMs = (System.nanoTime() - startTime) / 1_000_000;
            log.debug("DeepSeek 调用完成，choiceCount={}，costTimeMs={}", choiceCount, costTimeMs);

            return response;
        } catch (RestClientResponseException e) {
            // 第三方响应正文可能包含请求内容，因此日志和对外异常都不携带正文。
            long costTimeMs = (System.nanoTime() - startTime) / 1_000_000;
            log.error("DeepSeek API 调用失败，statusCode={}，costTimeMs={}",
                    e.getStatusCode(), costTimeMs);
            throw llmFailure("DeepSeek API 调用失败");
        } catch (Exception e) {
            log.error("DeepSeek API 调用异常", e);
            if (e instanceof BusinessException businessException) {
                throw businessException;
            }
            throw llmFailure("DeepSeek API 调用异常");
        }
    }

    /**
     * 构建第一次请求的 messages：system 提示词 + 多轮历史 + 当前用户问题。
     *
     * @param userMessage 用户问题
     * @param history 多轮对话历史
     * @return messages
     */
    private List<Map<String, Object>> buildFirstMessages(String userMessage,
                                                          List<ConversationMessage> history) {
        List<Map<String, Object>> messages = new ArrayList<>();

        messages.add(Map.of(
                "role", "system",
                "content", """
                        你是 SmartOps 企业智能运营 Agent 平台的智能助手。

                        你的任务：
                        1. 判断用户问题是否需要调用工具。
                        2. 如果用户问题涉及实时业务数据、数据库数据、库存、采购、销售、供应商、财务、运营日志等，优先调用合适的工具。
                        3. 如果需要调用工具，请准确提取工具参数。
                        4. 不要编造业务数据。
                        5. 如果没有合适工具，才直接用自然语言回答用户。
                        """
        ));

        addHistory(messages, history);

        messages.add(Map.of(
                "role", "user",
                "content", userMessage
        ));

        return messages;
    }

    /**
     * 构建第二次请求的 messages。
     *
     * 注意：
     * DeepSeek / OpenAI 工具调用协议要求：
     * 1. 先放 user 消息
     * 2. 再放 assistant 的 tool_calls
     * 3. 再放每个 role=tool 的工具结果
     *
     * @param userMessage 用户原始问题
     * @param toolCalls 工具调用列表
     * @param toolResults 工具执行结果列表
     * @return messages
     */
    private List<Map<String, Object>> buildSecondMessages(
            String userMessage,
            List<ConversationMessage> history,
            List<LlmToolCall> toolCalls,
            List<LlmToolResult> toolResults
    ) {
        List<Map<String, Object>> messages = new ArrayList<>();

        messages.add(Map.of(
                "role", "system",
                "content", """
                        你是 SmartOps 企业智能运营 Agent 平台的智能助手。

                        现在后端工具已经执行完成。
                        请根据工具返回结果，用简洁、准确、自然的中文回答用户。
                        不要编造工具结果中没有的数据。
                        如果工具结果为空，要明确告诉用户没有查询到相关数据。
                        如果有多个工具结果，请综合这些结果回答。
                        When knowledge results contain reference and sources, cite only backend-provided labels
                        in the form [来源N]. Never invent or rewrite a citation label.
                        """
        ));

        addHistory(messages, history);

        messages.add(Map.of(
                "role", "user",
                "content", userMessage
        ));

        /*
         * 构造 assistant 消息。
         *
         * 这里必须把第一次 DeepSeek 返回的 tool_calls 原样结构传回去。
         */
        Map<String, Object> assistantMessage = new LinkedHashMap<>();
        assistantMessage.put("role", "assistant");
        assistantMessage.put("content", null);
        assistantMessage.put("tool_calls", buildAssistantToolCalls(toolCalls));
        messages.add(assistantMessage);

        /*
         * 每个工具执行结果，都要用一条 role=tool 的消息返回。
         */
        for (LlmToolResult toolResult : toolResults) {
            Map<String, Object> toolMessage = new LinkedHashMap<>();
            toolMessage.put("role", "tool");
            toolMessage.put("tool_call_id", toolResult.getToolCallId());
            toolMessage.put("content", toJsonString(toolResult.getResult()));
            messages.add(toolMessage);
        }

        return messages;
    }

    /**
     * 把多轮对话历史追加到 messages。只接受 user / assistant 两种角色，跳过空消息。
     */
    private void addHistory(List<Map<String, Object>> messages,
                            List<ConversationMessage> history) {
        if (history == null) {
            return;
        }
        for (ConversationMessage message : history) {
            if (message == null || message.content() == null
                    || !("user".equals(message.role()) || "assistant".equals(message.role()))) {
                continue;
            }
            messages.add(Map.of("role", message.role(), "content", message.content()));
        }
    }

    /**
     * 把 LlmToolCall 列表转换成 assistant.tool_calls 格式。
     *
     * @param toolCalls 工具调用列表
     * @return DeepSeek tool_calls 格式
     */
    private List<Map<String, Object>> buildAssistantToolCalls(List<LlmToolCall> toolCalls) {
        List<Map<String, Object>> assistantToolCalls = new ArrayList<>();

        for (LlmToolCall toolCall : toolCalls) {
            assistantToolCalls.add(buildAssistantToolCall(toolCall));
        }

        return assistantToolCalls;
    }
    /**
     * 构建单个 assistant.tool_call。
     *
     * @param toolCall 工具调用
     * @return tool_call map
     */
    private Map<String, Object> buildAssistantToolCall(LlmToolCall toolCall) {
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", toolCall.getToolName());
        function.put("arguments", toJsonString(toolCall.getArguments()));

        Map<String, Object> toolCallMap = new LinkedHashMap<>();
        toolCallMap.put("id", toolCall.getToolCallId());
        toolCallMap.put("type", "function");
        toolCallMap.put("function", function);

        return toolCallMap;
    }

    /**
     * 把系统内部工具定义转换成 DeepSeek tools 格式
     * （每个元素为 {type:"function", function:{name, description, parameters}}）。
     *
     * @param tools 系统内部工具定义
     * @return DeepSeek tools 请求字段
     */
    private List<Map<String, Object>> buildDeepSeekTools(List<AgentToolDefinition> tools) {
        List<Map<String, Object>> deepSeekTools = new ArrayList<>();

        for (AgentToolDefinition toolDefinition : tools) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", toolDefinition.getToolName());
            function.put("description", toolDefinition.getDescription());
            function.put("parameters", buildParametersSchema(toolDefinition.getParams()));

            Map<String, Object> tool = new LinkedHashMap<>();
            tool.put("type", "function");
            tool.put("function", function);

            deepSeekTools.add(tool);
        }

        return deepSeekTools;
    }

    /**
     * 把工具参数定义转换成 JSON Schema（function.parameters 字段要求的格式）。
     *
     * @param params 工具参数定义
     * @return type=object 的 JSON Schema
     */
    private Map<String, Object> buildParametersSchema(List<AgentToolParam> params) {
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();

        if (params != null) {
            for (AgentToolParam param : params) {
                Map<String, Object> property = new LinkedHashMap<>();
                property.put("type", convertParamType(param.getType()));
                property.put("description", param.getDescription());

                properties.put(param.getName(), property);

                if (Boolean.TRUE.equals(param.getRequired())) {
                    required.add(param.getName());
                }
            }
        }

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        // 禁止大模型编造未声明的参数。
        schema.put("additionalProperties", false);

        return schema;
    }

    /**
     * 把参数类型收敛为 JSON Schema 合法类型，未识别的类型一律按 string 处理。
     */
    private String convertParamType(String type) {
        if (type == null || type.isBlank()) {
            return "string";
        }

        return switch (type) {
            case "string", "number", "integer", "boolean", "array", "object" -> type;
            default -> "string";
        };
    }

    /**
     * 把 DeepSeek 返回的 arguments JSON 字符串解析成参数 Map。
     *
     * @param argumentsJson 工具参数 JSON 字符串，可能为空
     * @return 参数 Map，空入参返回空 Map
     */
    private Map<String, Object> parseArguments(String argumentsJson) {
        if (argumentsJson == null || argumentsJson.isBlank()) {
            return Map.of();
        }

        try {
            return objectMapper.readValue(argumentsJson, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            // argumentsJson 可能包含业务查询条件，仅记录解析失败事实。
            log.error("解析 DeepSeek tool arguments 失败", e);
            throw llmFailure("解析 DeepSeek 工具参数失败");
        }
    }

    /**
     * 把对象序列化成 JSON 字符串，用于 tool 消息内容和 assistant.tool_calls.arguments。
     */
    private String toJsonString(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            // value 可能是工具结果，禁止在序列化失败时把原值写入日志。
            log.error("对象转 JSON 字符串失败", e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "工具数据处理失败");
        }
    }

    /**
     * 取第一个 choice 的 message，响应结构不完整时统一抛出业务异常。
     */
    private DeepSeekChatCompletionResponse.Message getFirstMessage(DeepSeekChatCompletionResponse response) {
        if (response == null || response.getChoices() == null || response.getChoices().isEmpty()) {
            throw llmFailure("DeepSeek 返回结果为空");
        }

        DeepSeekChatCompletionResponse.Choice choice = response.getChoices().get(0);

        if (choice.getMessage() == null) {
            throw llmFailure("DeepSeek 返回消息为空");
        }

        return choice.getMessage();
    }

    /**
     * 校验 DeepSeek 必填配置（地址、API Key、模型名），缺失时直接失败，不发起请求。
     */
    private void validateConfig() {
        if (deepSeekProperties.getBaseUrl() == null || deepSeekProperties.getBaseUrl().isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "大模型服务配置不完整");
        }

        if (deepSeekProperties.getApiKey() == null || deepSeekProperties.getApiKey().isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "大模型服务配置不完整");
        }

        if (deepSeekProperties.getModel() == null || deepSeekProperties.getModel().isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "大模型服务配置不完整");
        }
    }

    /**
     * 统一创建大模型调用异常，避免各调用点暴露第三方响应细节。
     */
    private BusinessException llmFailure(String safeMessage) {
        return new BusinessException(ErrorCode.LLM_CALL_FAILED, safeMessage);
    }
}
