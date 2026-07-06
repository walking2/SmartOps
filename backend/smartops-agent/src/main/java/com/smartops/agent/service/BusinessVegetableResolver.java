package com.smartops.agent.service;

import com.smartops.agent.context.PendingToolCallContext;
import com.smartops.agent.dto.StockQueryResultDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * 第二阶段业务工具共用的菜品标准化与歧义暂停组件。
 */
@Component
@RequiredArgsConstructor
public class BusinessVegetableResolver {
    /** 菜品别名服务：名称标准化。 */
    private final VegetableAliasService vegetableAliasService;
    /** 澄清上下文服务：多义时保存待确认的工具调用。 */
    private final AgentClarificationService clarificationService;

    /**
     * 标准化菜品名称，并在出现多候选时保存待澄清工具上下文。
     *
     * @param vegetableName 用户输入的菜品名称，可为空
     * @param toolName 当前工具名称
     * @param arguments 当前工具完整参数
     * @return 唯一匹配时返回标准名；无法继续执行时返回终止结果
     */
    public Resolution resolve(String vegetableName, String toolName, Map<String, Object> arguments) {
        if (!StringUtils.hasText(vegetableName)) {
            return new Resolution(null, null);
        }
        StockQueryResultDTO normalized = vegetableAliasService.getStandardName(vegetableName);
        // 唯一匹配时只向 SQL 传标准名称，避免别名导致查询不到业务数据。
        if (!normalized.isNeedConfirm() && !StringUtils.hasText(normalized.getMessage())) {
            return new Resolution(normalized.getStandardName(), null);
        }
        if (normalized.isNeedConfirm()) {
            // 保存工具名、原参数和待替换字段，用户下一轮选择后可恢复原调用。
            String conversationId = internalConversationId(arguments);
            PendingToolCallContext context = new PendingToolCallContext();
            context.setConversationId(conversationId);
            context.setToolName(toolName);
            context.setFieldName("vegetableName");
            context.setArguments(arguments == null ? Map.of() : Map.copyOf(arguments));
            context.setCandidates(normalized.getCandidates());
            context.setCreatedTime(LocalDateTime.now());
            clarificationService.savePendingContext(context);
            normalized.setConversationId(conversationId);
        }
        return new Resolution(null, normalized);
    }

    /**
     * 优先沿用 AgentChatService 注入的会话 ID，直接调用工具时才创建临时 ID。
     */
    private String internalConversationId(Map<String, Object> arguments) {
        Object value = arguments == null ? null : arguments.get("_conversationId");
        return value == null || value.toString().isBlank()
                ? UUID.randomUUID().toString() : value.toString();
    }

    /**
     * 标准化结果：standardName 非空表示可继续查询；
     * terminalResult 非空表示本次工具应直接以该结果终止（多义待澄清或匹配失败）。
     */
    public record Resolution(String standardName, StockQueryResultDTO terminalResult) {
    }
}
