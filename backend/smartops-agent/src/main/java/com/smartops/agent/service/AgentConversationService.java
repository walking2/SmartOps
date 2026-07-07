package com.smartops.agent.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import com.smartops.agent.domain.AgentChatMessage;
import com.smartops.agent.domain.AgentChatSession;
import com.smartops.agent.dto.AgentChatMessageDTO;
import com.smartops.agent.dto.AgentSessionSummaryDTO;
import com.smartops.agent.dto.ConversationMessage;
import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import com.smartops.agent.mapper.AgentChatMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Agent 多轮会话持久化服务。
 * 每轮开始时读取同一用户、同一会话的最近 10 轮，再保存当前用户消息；
 * 回答完成后保存助手消息和可追溯知识来源。
 */
@Service
@RequiredArgsConstructor
public class AgentConversationService {

    /** 历史消息条数上限：最近 20 条（即约 10 轮问答）。 */
    private static final int HISTORY_MESSAGE_LIMIT = 20;
    /** 会话列表返回上限。 */
    private static final int SESSION_LIST_LIMIT = 50;
    /** 历史回放一次拉取的消息条数上限。 */
    private static final int HISTORY_VIEW_LIMIT = 200;

    /** 会话与消息表 Mapper。 */
    private final AgentChatMapper mapper;
    /** JSON 序列化器：知识来源写入 metadata_json。 */
    private final ObjectMapper objectMapper;

    /**
     * 开始新一轮对话。历史消息必须在写入当前问题前读取，避免当前问题
     * 同时作为“历史”和“本轮输入”重复发送给模型。
     *
     * @param userId         当前用户 ID
     * @param conversationId 会话 ID（首次使用时会自动创建会话记录）
     * @param userMessage    本轮用户消息（会持久化为 USER 消息）
     * @return 本轮之前的历史消息列表（最多 {@link #HISTORY_MESSAGE_LIMIT} 条）
     * @throws BusinessException conversationId 已属于其他用户时拒绝访问
     */
    @Transactional
    public List<ConversationMessage> beginTurn(Long userId, String conversationId, String userMessage) {
        Long ownerId = mapper.selectSessionUserId(conversationId);
        if (ownerId != null && !ownerId.equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该会话");
        }
        AgentChatSession session = new AgentChatSession();
        session.setSessionId(conversationId);
        session.setUserId(userId);
        session.setTitle(abbreviate(userMessage, 128));
        session.setBusinessScene("GENERAL");
        session.setStatus("ACTIVE");
        mapper.upsertSession(session);

        List<ConversationMessage> history = mapper.selectRecentMessages(
                        conversationId, userId, HISTORY_MESSAGE_LIMIT)
                .stream()
                .map(message -> new ConversationMessage(
                        message.getRole().toLowerCase(), message.getContent()))
                .toList();

        insertMessage(userId, conversationId, "USER", "CHAT", userMessage, null);
        return history;
    }

    /**
     * 续跑时重建多轮历史（不重跑 {@link #beginTurn}，避免重复插入本轮用户消息）。
     *
     * <p>处理：
     * <ol>
     *   <li>归属校验同 beginTurn；</li>
     *   <li>读取最近消息，若末条恰为本轮 USER 消息（首跑已落库），从历史中剔除；</li>
     *   <li>若末条不是本轮消息（首跑在 beginTurn 落库前即失败），幂等补插本轮 USER 消息，
     *       保证会话记录完整（补插后仍不计入返回的历史）。</li>
     * </ol></p>
     *
     * @param userId         当前用户 ID
     * @param conversationId 会话 ID
     * @param userMessage    本轮用户消息
     * @return 本轮之前的历史消息列表（不含本轮输入）
     * @throws BusinessException conversationId 属于其他用户时拒绝访问
     */
    @Transactional
    public List<ConversationMessage> loadHistoryForResume(Long userId, String conversationId, String userMessage) {
        Long ownerId = mapper.selectSessionUserId(conversationId);
        if (ownerId != null && !ownerId.equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该会话");
        }
        List<AgentChatMessage> recent = mapper.selectRecentMessages(
                conversationId, userId, HISTORY_MESSAGE_LIMIT + 1);
        boolean currentTurnPersisted = !recent.isEmpty()
                && "USER".equalsIgnoreCase(recent.get(recent.size() - 1).getRole())
                && userMessage.equals(recent.get(recent.size() - 1).getContent());
        if (currentTurnPersisted) {
            // 末条即首跑已落库的本轮用户消息，从历史中剔除，避免当前问题重复进入模型上下文
            recent = recent.subList(0, recent.size() - 1);
        } else {
            // 首跑在 beginTurn 落库前即失败：幂等补插本轮 USER 消息，保证会话记录完整
            insertMessage(userId, conversationId, "USER", "CHAT", userMessage, null);
        }
        return recent.stream()
                .map(message -> new ConversationMessage(
                        message.getRole().toLowerCase(), message.getContent()))
                .toList();
    }

    /**
     * 保存最终回答；RAG 来源放入 metadata_json，不混入正文。
     *
     * @param userId         当前用户 ID
     * @param conversationId 会话 ID
     * @param answer         助手最终回答文本
     * @param sources        知识库引用来源（可为空）
     * @param clarification  本轮是否处于澄清等待状态（决定消息类型）
     */
    @Transactional
    public void completeTurn(Long userId, String conversationId, String answer,
                             List<KnowledgeSourceDTO> sources,
                             boolean clarification) {
        String type = clarification ? "CLARIFICATION"
                : sources != null && !sources.isEmpty() ? "RAG" : "CHAT";
        String metadata = sources == null || sources.isEmpty()
                ? null : toJson(Map.of("sources", sources));
        insertMessage(userId, conversationId, "ASSISTANT", type, answer, metadata);
    }

    /**
     * 列出当前用户的历史会话（未删除，按最后消息时间倒序，最多 {@link #SESSION_LIST_LIMIT} 个）。
     *
     * @param userId 当前用户 ID
     * @return 会话摘要列表
     */
    @Transactional(readOnly = true)
    public List<AgentSessionSummaryDTO> listSessions(Long userId) {
        return mapper.selectSessionsByUser(userId, SESSION_LIST_LIMIT).stream()
                .map(this::toSessionSummary)
                .toList();
    }

    /**
     * 查询某会话的历史问答消息（含知识来源）供前端回放。
     *
     * @param userId    当前用户 ID
     * @param sessionId 会话 ID
     * @return 按时间正序的历史消息列表
     * @throws BusinessException 会话不存在或不属于当前用户
     */
    @Transactional(readOnly = true)
    public List<AgentChatMessageDTO> getSessionHistory(Long userId, String sessionId) {
        requireSessionOwner(userId, sessionId);
        return mapper.selectRecentMessages(sessionId, userId, HISTORY_VIEW_LIMIT).stream()
                .map(this::toMessageDto)
                .toList();
    }

    /**
     * 软删除会话（状态置 DELETED，消息记录保留）。
     *
     * @param userId    当前用户 ID
     * @param sessionId 会话 ID
     * @throws BusinessException 会话不存在或不属于当前用户
     */
    @Transactional
    public void deleteSession(Long userId, String sessionId) {
        requireSessionOwner(userId, sessionId);
        mapper.softDeleteSession(sessionId, userId);
    }

    /** 会话归属校验：不存在报参数错误，非本人报 FORBIDDEN。 */
    private void requireSessionOwner(Long userId, String sessionId) {
        Long ownerId = mapper.selectSessionUserId(sessionId);
        if (ownerId == null) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "会话不存在");
        }
        if (!ownerId.equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该会话");
        }
    }

    /** 会话实体转列表摘要 DTO（不暴露 userId）。 */
    private AgentSessionSummaryDTO toSessionSummary(AgentChatSession session) {
        AgentSessionSummaryDTO dto = new AgentSessionSummaryDTO();
        dto.setSessionId(session.getSessionId());
        dto.setTitle(session.getTitle());
        dto.setBusinessScene(session.getBusinessScene());
        dto.setStatus(session.getStatus());
        dto.setLastMessageTime(session.getLastMessageTime());
        dto.setCreateTime(session.getCreateTime());
        return dto;
    }

    /** 消息实体转 DTO，并从 metadata_json 解析知识来源。 */
    private AgentChatMessageDTO toMessageDto(AgentChatMessage message) {
        AgentChatMessageDTO dto = new AgentChatMessageDTO();
        dto.setId(message.getId());
        dto.setRole(message.getRole());
        dto.setMessageType(message.getMessageType());
        dto.setContent(message.getContent());
        dto.setSources(parseSources(message.getMetadataJson()));
        dto.setCreateTime(message.getCreateTime());
        return dto;
    }

    /** 从 metadata_json 的 "sources" 节点解析知识来源；无或解析失败返回空列表。 */
    private List<KnowledgeSourceDTO> parseSources(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return List.of();
        }
        try {
            JsonNode sources = objectMapper.readTree(metadataJson).get("sources");
            if (sources == null || !sources.isArray()) {
                return List.of();
            }
            return objectMapper.convertValue(sources, new TypeReference<List<KnowledgeSourceDTO>>() {
            });
        } catch (Exception exception) {
            return List.of();
        }
    }

    /** 插入一条会话消息记录（USER / ASSISTANT 通用）。 */
    private void insertMessage(Long userId, String conversationId, String role, String type,
                               String content, String metadataJson) {
        AgentChatMessage message = new AgentChatMessage();
        message.setSessionId(conversationId);
        message.setUserId(userId);
        message.setRole(role);
        message.setMessageType(type);
        message.setContent(content);
        message.setMetadataJson(metadataJson);
        mapper.insertMessage(message);
    }

    /** 会话元数据序列化为 JSON 字符串。 */
    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize conversation metadata", exception);
        }
    }

    /** 截断超长文本（用于会话标题），最长保留 maxLength 个字符。 */
    private String abbreviate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
