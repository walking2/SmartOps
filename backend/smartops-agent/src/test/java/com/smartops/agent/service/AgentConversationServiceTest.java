package com.smartops.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.domain.AgentChatMessage;
import com.smartops.agent.domain.AgentChatSession;
import com.smartops.agent.dto.AgentChatMessageDTO;
import com.smartops.agent.dto.AgentSessionSummaryDTO;
import com.smartops.agent.dto.ConversationMessage;
import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import com.smartops.agent.mapper.AgentChatMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * AgentConversationService 会话管理服务的单元测试：验证回合开始时的历史加载顺序与回合结束时的来源元数据落库。
 */
@ExtendWith(MockitoExtension.class)
class AgentConversationServiceTest {
    @Mock private AgentChatMapper mapper;
    private AgentConversationService service;

    /** 使用 mock 的会话 Mapper 构造被测服务。 */
    @BeforeEach
    void setUp() {
        service = new AgentConversationService(mapper, new ObjectMapper());
    }

    /** 给定会话已有历史消息，当开始新回合时，应先校验归属并读取历史，再保存本次用户消息（顺序敏感）。 */
    @Test
    void loadsCurrentSessionHistoryBeforeSavingUserMessage() {
        AgentChatMessage user = message("USER", "first question");
        AgentChatMessage assistant = message("ASSISTANT", "first answer");
        when(mapper.selectSessionUserId("session-1")).thenReturn(null);
        when(mapper.selectRecentMessages("session-1", 10L, 20))
                .thenReturn(List.of(user, assistant));

        List<ConversationMessage> history = service.beginTurn(10L, "session-1", "follow up");

        assertEquals(List.of(
                new ConversationMessage("user", "first question"),
                new ConversationMessage("assistant", "first answer")), history);
        InOrder order = inOrder(mapper);
        order.verify(mapper).selectSessionUserId("session-1");
        order.verify(mapper).upsertSession(any(AgentChatSession.class));
        order.verify(mapper).selectRecentMessages("session-1", 10L, 20);
        order.verify(mapper).insertMessage(argThat(saved ->
                "USER".equals(saved.getRole()) && "follow up".equals(saved.getContent())));
    }

    /** 给定回答携带知识来源，当完成回合时，助手消息应以 RAG 类型落库并将来源序列化进元数据 JSON。 */
    @Test
    void savesAssistantSourcesAsMetadata() {
        KnowledgeSourceDTO source = new KnowledgeSourceDTO();
        source.setReference("source-1");
        source.setChunkId(7L);

        service.completeTurn(10L, "session-1", "answer", List.of(source), false);

        verify(mapper).insertMessage(argThat(saved ->
                "ASSISTANT".equals(saved.getRole())
                        && "RAG".equals(saved.getMessageType())
                        && saved.getMetadataJson().contains("source-1")
                        && saved.getMetadataJson().contains("\"chunkId\":7")));
    }

    /** 给定末条恰为本轮 USER 消息（首跑已落库），续跑重建历史时应剔除本轮消息且不重复插入。 */
    @Test
    void resumeHistoryDropsAlreadyPersistedCurrentTurn() {
        AgentChatMessage prevUser = message("USER", "上一轮问题");
        AgentChatMessage prevAssistant = message("ASSISTANT", "上一轮回答");
        AgentChatMessage currentUser = message("USER", "本轮问题");
        when(mapper.selectSessionUserId("session-1")).thenReturn(10L);
        when(mapper.selectRecentMessages("session-1", 10L, 21))
                .thenReturn(List.of(prevUser, prevAssistant, currentUser));

        List<ConversationMessage> history = service.loadHistoryForResume(10L, "session-1", "本轮问题");

        assertEquals(List.of(
                new ConversationMessage("user", "上一轮问题"),
                new ConversationMessage("assistant", "上一轮回答")), history);
        verify(mapper, never()).insertMessage(any());
    }

    /** 给定首跑在落库前即失败（末条非本轮消息），续跑重建历史时应幂等补插本轮 USER 消息。 */
    @Test
    void resumeHistoryReinsertsMissingCurrentTurn() {
        AgentChatMessage prevAssistant = message("ASSISTANT", "上一轮回答");
        when(mapper.selectSessionUserId("session-1")).thenReturn(10L);
        when(mapper.selectRecentMessages("session-1", 10L, 21))
                .thenReturn(List.of(prevAssistant));

        List<ConversationMessage> history = service.loadHistoryForResume(10L, "session-1", "本轮问题");

        assertEquals(List.of(new ConversationMessage("assistant", "上一轮回答")), history);
        verify(mapper).insertMessage(argThat(saved ->
                "USER".equals(saved.getRole()) && "本轮问题".equals(saved.getContent())));
    }

    /** 给定会话属于其他用户，续跑重建历史时应拒绝访问。 */
    @Test
    void resumeHistoryRejectsOtherUsersSession() {
        when(mapper.selectSessionUserId("session-1")).thenReturn(999L);

        assertThrows(com.smartops.agent.common.BusinessException.class,
                () -> service.loadHistoryForResume(10L, "session-1", "本轮问题"));
    }

    /** 给定用户有历史会话，当列出会话时，应映射为摘要 DTO（不暴露 userId）。 */
    @Test
    void listSessionsMapsToSummary() {
        AgentChatSession s = new AgentChatSession();
        s.setSessionId("sess-1");
        s.setTitle("库存问题");
        s.setBusinessScene("GENERAL");
        s.setStatus("ACTIVE");
        when(mapper.selectSessionsByUser(10L, 50)).thenReturn(List.of(s));

        List<AgentSessionSummaryDTO> result = service.listSessions(10L);

        assertEquals(1, result.size());
        assertEquals("sess-1", result.get(0).getSessionId());
        assertEquals("库存问题", result.get(0).getTitle());
    }

    /** 给定会话属于其他用户，当查询历史消息时，应抛 FORBIDDEN。 */
    @Test
    void getSessionHistoryRejectsOtherUsersSession() {
        when(mapper.selectSessionUserId("sess-1")).thenReturn(999L);

        assertThrows(BusinessException.class, () -> service.getSessionHistory(10L, "sess-1"));
        verify(mapper, never()).selectRecentMessages(anyString(), anyLong(), anyInt());
    }

    /** 给定会话不存在，当查询历史消息时，应抛业务异常。 */
    @Test
    void getSessionHistoryRejectsMissingSession() {
        when(mapper.selectSessionUserId("sess-x")).thenReturn(null);

        assertThrows(BusinessException.class, () -> service.getSessionHistory(10L, "sess-x"));
    }

    /** 给定助手消息的 metadata 含知识来源，当查询历史时，应解析出 sources。 */
    @Test
    void getSessionHistoryParsesSourcesFromMetadata() {
        when(mapper.selectSessionUserId("sess-1")).thenReturn(10L);
        AgentChatMessage user = message("USER", "查一下制度");
        AgentChatMessage assistant = message("ASSISTANT", "见来源1");
        assistant.setMetadataJson("{\"sources\":[{\"reference\":\"来源1\",\"chunkId\":7}]}");
        when(mapper.selectRecentMessages("sess-1", 10L, 200)).thenReturn(List.of(user, assistant));

        List<AgentChatMessageDTO> history = service.getSessionHistory(10L, "sess-1");

        assertEquals(2, history.size());
        assertTrue(history.get(0).getSources().isEmpty());                 // USER 消息无来源
        assertEquals(1, history.get(1).getSources().size());               // ASSISTANT 解析出 1 条
        assertEquals("来源1", history.get(1).getSources().get(0).getReference());
    }

    /** 给定合法会话，当删除时，应校验归属后委托 mapper 软删除。 */
    @Test
    void deleteSessionChecksOwnerThenSoftDeletes() {
        when(mapper.selectSessionUserId("sess-1")).thenReturn(10L);

        service.deleteSession(10L, "sess-1");

        verify(mapper).softDeleteSession("sess-1", 10L);
    }

    /** 给定会话属于其他用户，当删除时，应抛 FORBIDDEN 且不触达软删除。 */
    @Test
    void deleteSessionRejectsOtherUsersSession() {
        when(mapper.selectSessionUserId("sess-1")).thenReturn(999L);

        assertThrows(BusinessException.class, () -> service.deleteSession(10L, "sess-1"));
        verify(mapper, never()).softDeleteSession(anyString(), anyLong());
    }

    /** 构造指定角色与内容的会话消息，简化测试数据准备。 */
    private AgentChatMessage message(String role, String content) {
        AgentChatMessage message = new AgentChatMessage();
        message.setRole(role);
        message.setContent(content);
        return message;
    }
}
