package com.smartops.agent.service;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.agent.client.LlmClient;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import com.smartops.agent.context.PendingToolCallContext;
import com.smartops.agent.deepseek.dto.LlmToolResult;
import com.smartops.agent.dto.*;
import com.smartops.agent.knowledge.dto.KnowledgeSearchResult;
import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import com.smartops.agent.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;


/**
 * Agent 对话核心服务。
 *
 * 作用：
 * 1. 接收用户自然语言问题。
 * 2. 获取系统当前可用工具列表。
 * 3. 调用 DeepSeek 判断是否需要工具调用。
 * 4. 如果需要工具调用，执行一个或多个工具。
 * 5. 把工具结果交给 DeepSeek 总结。
 * 6. 返回最终自然语言答案。
 */
@Service
@RequiredArgsConstructor
public class AgentChatService {

    /**
     * Agent 工具注册中心。
     *
     * 作用：
     * 获取当前系统所有可用工具定义。
     */
    private final AgentToolRegistry agentToolRegistry;

    /**
     * Agent 工具执行服务。
     *
     * 作用：
     * 根据工具名称和参数，找到对应工具并执行。
     */
    private final AgentToolExecuteService agentToolExecuteService;

    /**
     * 大模型客户端。
     *
     * 当前实现类是 DeepSeekLlmClient。
     */
    private final LlmClient llmClient;
    private final AgentClarificationService agentClarificationService;
    private final AgentConversationService agentConversationService;
    private final CurrentUserService currentUserService;

    /**
     * Agent 对话入口。
     *
     * @param request 用户问题请求体
     * @return Agent 最终回答
     */

    public AgentChatResponse chat(AgentChatRequest request) {
        validateRequest(request);

        String userMessage = request.getMessage().trim();
        String conversationId = StringUtils.hasText(request.getConversationId())
                ? request.getConversationId() : UUID.randomUUID().toString();
        Long userId = currentUserService.getUserId();
        List<ConversationMessage> history = agentConversationService.beginTurn(
                userId, conversationId, userMessage);

        PendingToolCallContext pending = agentClarificationService.getPendingContext(conversationId);
        if (pending != null) {
            return completeTurn(resumePendingCall(conversationId, userMessage, history, pending));
        }

        // 1. 获取所有可用工具
        List<AgentToolDefinition> tools = agentToolRegistry.getAvailableTools();

        // 2. 让大模型判断是否需要调用工具
        LlmChatResponse llmResponse = llmClient.chatWithTools(userMessage, history, tools);

        // 3. 如果不需要工具，直接返回大模型答案
        if (Boolean.FALSE.equals(llmResponse.getNeedToolCall())) {
            return completeTurn(response(llmResponse.getAnswer(), conversationId, false, List.of()));
        }


        /*
         * 4. 获取大模型返回的工具调用列表。
         *
         * 单工具调用时，列表里只有一个。
         * 多工具调用时，列表里可以有多个。
         */
        List<LlmToolCall> toolCalls = llmResponse.getToolCall();

        if (toolCalls == null || toolCalls.isEmpty()) {
            throw new BusinessException(ErrorCode.LLM_CALL_FAILED, "大模型返回的工具调用信息不完整");
        }

        /*
         * 5. 循环执行所有工具调用。
         */
        List<LlmToolResult> toolResults = executeToolCalls(toolCalls, conversationId, userMessage);

        AgentChatResponse clarification = findClarification(toolResults, conversationId);
        if (clarification != null) {
            return completeTurn(clarification);
        }

        /*
         * 6. 第二次调用大模型。
         *
         * 把工具执行结果交给 DeepSeek，
         * 让它生成最终自然语言回答。
         */
        String finalAnswer = llmClient.summarizeToolResult(
                userMessage, history, toolCalls, toolResults);

        return completeTurn(response(finalAnswer, conversationId, false, List.of(),
                extractKnowledgeSources(toolResults)));


    }


    /**
     * 循环执行大模型返回的工具调用列表。
     *
     * @param toolCalls 工具调用列表
     * @return 工具执行结果列表
     */
    private List<LlmToolResult> executeToolCalls(List<LlmToolCall> toolCalls, String conversationId,
                                                 String userQuestion) {
        List<LlmToolResult> toolResults = new ArrayList<>();

        for (LlmToolCall toolCall : toolCalls) {
            if (toolCall == null) {
                continue;
            }

            if (toolCall.getToolName() == null || toolCall.getToolName().isBlank()) {
                throw new BusinessException(ErrorCode.LLM_CALL_FAILED, "大模型返回的工具名称为空");
            }

            AgentToolExecuteRequest executeRequest = new AgentToolExecuteRequest();
            executeRequest.setToolName(toolCall.getToolName());
            executeRequest.setConversationId(conversationId);
            executeRequest.setUserId(currentUserService.getUserId());
            executeRequest.setUserQuestion(userQuestion);
            Map<String, Object> arguments = new HashMap<>(getSafeArguments(toolCall));
            arguments.put("_conversationId", conversationId);
            executeRequest.setParams(arguments);

            Object result = agentToolExecuteService.execute(executeRequest);

            LlmToolResult toolResult = new LlmToolResult();
            toolResult.setToolCallId(toolCall.getToolCallId());
            toolResult.setToolName(toolCall.getToolName());
            toolResult.setResult(result);

            toolResults.add(toolResult);
        }

        return toolResults;
    }
    /**
     * 获取安全的工具参数。
     *
     * 如果大模型没有传参数，返回空 Map，避免空指针。
     *
     * @param toolCall 工具调用信息
     * @return 工具参数
     */
    private Map<String, Object> getSafeArguments(LlmToolCall toolCall) {
        if (toolCall.getArguments() == null) {
            return Map.of();
        }

        return toolCall.getArguments();
    }

    /**
     * 校验用户请求。
     *
     * @param request 用户请求
     */
    private void validateRequest(AgentChatRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求不能为空");
        }

        if (request.getMessage() == null || request.getMessage().isBlank()) {
            throw new IllegalArgumentException("用户消息不能为空");
        }
    }

    private AgentChatResponse resumePendingCall(String conversationId, String userMessage,
                                                List<ConversationMessage> history,
                                                PendingToolCallContext pending) {
        if (isCancelMessage(userMessage)) {
            agentClarificationService.clearPendingContext(conversationId);
            return response("已取消本次查询。", conversationId, false, List.of());
        }

        VegetableAliasDTO selected = pending.getCandidates().stream()
                .filter(candidate -> userMessage.equalsIgnoreCase(candidate.getStandardName())
                        || userMessage.equalsIgnoreCase(candidate.getAliasName()))
                .findFirst().orElse(null);
        if (selected == null) {
            return response("请选择候选项中的具体菜品，或回复“取消”。", conversationId,
                    true, pending.getCandidates());
        }

        agentClarificationService.consumePendingContext(conversationId);
        Map<String, Object> arguments = new HashMap<>(pending.getArguments());
        arguments.put(pending.getFieldName(), selected.getStandardName());
        arguments.put("_conversationId", conversationId);

        LlmToolCall toolCall = new LlmToolCall();
        toolCall.setToolCallId("clarification-" + UUID.randomUUID());
        toolCall.setToolName(pending.getToolName());
        toolCall.setArguments(arguments);
        List<LlmToolResult> results = executeToolCalls(List.of(toolCall), conversationId, userMessage);
        String answer = llmClient.summarizeToolResult(
                userMessage, history, List.of(toolCall), results);
        return response(answer, conversationId, false, List.of(), extractKnowledgeSources(results));
    }

    private AgentChatResponse findClarification(List<LlmToolResult> toolResults, String conversationId) {
        for (LlmToolResult toolResult : toolResults) {
            if (toolResult.getResult() instanceof AgentToolExecuteResult execution
                    && execution.isNeedClarification()
                    && execution.getResult() instanceof StockQueryResultDTO data) {
                String id = StringUtils.hasText(data.getConversationId())
                        ? data.getConversationId() : conversationId;
                return response(data.getMessage(), id, true, data.getCandidates());
            }
        }
        return null;
    }

    private AgentChatResponse response(String answer, String conversationId, boolean needClarification,
                                       List<VegetableAliasDTO> candidates) {
        return response(answer, conversationId, needClarification, candidates, List.of());
    }

    private AgentChatResponse response(String answer, String conversationId, boolean needClarification,
                                       List<VegetableAliasDTO> candidates,
                                       List<KnowledgeSourceDTO> sources) {
        AgentChatResponse response = new AgentChatResponse();
        response.setAnswer(answer);
        response.setConversationId(conversationId);
        response.setNeedClarification(needClarification);
        response.setCandidates(candidates == null ? List.of() : candidates);
        response.setSources(sources == null ? List.of() : sources);
        return response;
    }

    private List<KnowledgeSourceDTO> extractKnowledgeSources(List<LlmToolResult> toolResults) {
        List<KnowledgeSourceDTO> sources = new ArrayList<>();
        for (LlmToolResult toolResult : toolResults) {
            Object result = toolResult.getResult();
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

    private AgentChatResponse completeTurn(AgentChatResponse response) {
        agentConversationService.completeTurn(currentUserService.getUserId(), response.getConversationId(), response.getAnswer(),
                response.getSources(), response.isNeedClarification());
        return response;
    }

    private boolean isCancelMessage(String message) {
        return List.of("取消", "算了", "不用了").contains(message.trim());
    }
}
