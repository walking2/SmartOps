package com.smartops.agent.mapper;

import com.smartops.agent.domain.AgentChatMessage;
import com.smartops.agent.domain.AgentChatSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 会话归属校验、会话更新和消息持久化接口。SQL 定义在 resources/mapper/AgentChatMapper.xml 中。 */
@Mapper
public interface AgentChatMapper {
    /** 查询会话所属用户 ID，用于校验会话归属，会话不存在时返回 null。 */
    Long selectSessionUserId(@Param("sessionId") String sessionId);

    /** 新增会话；若 sessionId 已存在则仅刷新最后消息时间和更新时间。 */
    int upsertSession(AgentChatSession session);

    /** 写入一条对话消息，自增主键回填到 message.id。 */
    int insertMessage(AgentChatMessage message);

    /**
     * 查询会话内最近的 USER/ASSISTANT 消息，结果按时间正序返回。
     *
     * @param sessionId 会话唯一编号
     * @param userId 用户 ID（双重校验会话归属）
     * @param limit 最多返回的消息条数
     */
    List<AgentChatMessage> selectRecentMessages(@Param("sessionId") String sessionId,
                                                @Param("userId") Long userId,
                                                @Param("limit") int limit);

    /**
     * 查询某用户未删除的会话列表，按最后消息时间倒序。
     *
     * @param userId 用户 ID
     * @param limit  最多返回的会话数
     */
    List<AgentChatSession> selectSessionsByUser(@Param("userId") Long userId,
                                                @Param("limit") int limit);

    /**
     * 软删除会话（状态置 DELETED），WHERE 带 user_id 防越权。
     *
     * @return 影响行数（0 表示会话不存在或不属于该用户）
     */
    int softDeleteSession(@Param("sessionId") String sessionId, @Param("userId") Long userId);
}
