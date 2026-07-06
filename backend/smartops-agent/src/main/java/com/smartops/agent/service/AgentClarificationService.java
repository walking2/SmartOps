package com.smartops.agent.service;

import com.smartops.agent.context.PendingToolCallContext;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agent 澄清上下文服务。
 *
 * 当前版本先用内存 Map 保存待确认上下文。
 *
 * 后面如果做企业级增强，可以替换成：
 * 1. Redis；
 * 2. MySQL agent_pending_context 表；
 * 3. 会话状态表。
 */
@Service
public class AgentClarificationService {
    /** 待确认上下文的有效期：超过 10 分钟未确认视为过期。 */
    private static final Duration CONTEXT_TTL = Duration.ofMinutes(10);

    /**
     * 待确认上下文缓存。
     *
     * key：conversationId
     * value：待确认工具调用上下文
     */
    private final Map<String, PendingToolCallContext> pendingContextMap = new ConcurrentHashMap<>();

    /**
     * 保存待确认上下文。
     */
    public void savePendingContext(PendingToolCallContext context) {
        if (context == null || !StringUtils.hasText(context.getConversationId())) {
            throw new IllegalArgumentException("待确认上下文 conversationId 不能为空");
        }

        pendingContextMap.put(context.getConversationId(), context);
    }

    /**
     * 根据 conversationId 获取待确认上下文。
     */
    public PendingToolCallContext getPendingContext(String conversationId) {
        if (!StringUtils.hasText(conversationId)) {
            return null;
        }

        PendingToolCallContext context = pendingContextMap.get(conversationId);
        // 惰性过期：读取时发现超过 TTL 才清除，无后台清理线程
        if (context != null && isExpired(context)) {
            pendingContextMap.remove(conversationId);
            return null;
        }
        return context;
    }

    /**
     * 消费待确认上下文。
     *
     * 用户确认后，这个上下文就应该移除，避免重复确认导致重复执行工具。
     */
    public PendingToolCallContext consumePendingContext(String conversationId) {
        if (!StringUtils.hasText(conversationId)) {
            return null;
        }

        return pendingContextMap.remove(conversationId);
    }

    /**
     * 清除待确认上下文（用户主动取消澄清时调用）。
     *
     * @param conversationId 会话 ID
     */
    public void clearPendingContext(String conversationId) {
        if (StringUtils.hasText(conversationId)) {
            pendingContextMap.remove(conversationId);
        }
    }

    /** 判断上下文是否已过期（缺少创建时间的也按过期处理）。 */
    private boolean isExpired(PendingToolCallContext context) {
        return context.getCreatedTime() == null
                || context.getCreatedTime().plus(CONTEXT_TTL).isBefore(LocalDateTime.now());
    }
}
