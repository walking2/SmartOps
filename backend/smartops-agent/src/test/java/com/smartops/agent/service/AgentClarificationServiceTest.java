package com.smartops.agent.service;

import com.smartops.agent.context.PendingToolCallContext;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * AgentClarificationService 澄清上下文服务的单元测试：验证待确认工具调用上下文的过期清理与主动清除。
 */
class AgentClarificationServiceTest {
    /** 给定创建时间已超过有效期的待确认上下文，当读取或消费它时，应返回 null 并自动移除。 */
    @Test
    void expiredContextIsRemovedWhenRead() {
        AgentClarificationService service = new AgentClarificationService();
        PendingToolCallContext context = new PendingToolCallContext();
        context.setConversationId("expired-conversation");
        // 超过十分钟的上下文应失效，避免旧选择误触发历史查询。
        context.setCreatedTime(LocalDateTime.now().minusMinutes(11));
        service.savePendingContext(context);

        assertNull(service.getPendingContext("expired-conversation"));
        assertNull(service.consumePendingContext("expired-conversation"));
    }

    /** 给定已保存的待确认上下文，当主动清除后再读取时，应返回 null。 */
    @Test
    void clearRemovesPendingContext() {
        AgentClarificationService service = new AgentClarificationService();
        PendingToolCallContext context = new PendingToolCallContext();
        context.setConversationId("cancel-conversation");
        context.setCreatedTime(LocalDateTime.now());
        service.savePendingContext(context);

        service.clearPendingContext("cancel-conversation");

        assertNull(service.getPendingContext("cancel-conversation"));
    }
}
