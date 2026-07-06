package com.smartops.agent.mapper;

import com.smartops.agent.domain.AgentChatStep;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 流式对话步骤事件 Mapper，对应数据库表 agent_chat_step。
 * SQL 直接通过注解定义（无对应 XML 文件），供前端按游标增量拉取一次 run 的执行进度。
 */
@Mapper
public interface AgentChatStepMapper {
    /** 写入一条步骤事件，自增主键回填到 step.id（作为流式事件游标）。 */
    @Insert("""
            INSERT INTO agent_chat_step (
                run_id, session_id, user_id, step_id, event_type, step_type,
                title, status, message, cost_time_ms, payload_json
            ) VALUES (
                #{runId}, #{sessionId}, #{userId}, #{stepId}, #{eventType}, #{stepType},
                #{title}, #{status}, #{message}, #{costTimeMs}, #{payloadJson}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentChatStep step);

    /**
     * 按游标增量查询指定 run 中 ID 大于 afterEventId 的步骤事件，按 ID 升序返回。
     *
     * @param runId 流式对话运行编号
     * @param afterEventId 上次已消费的最大事件 ID（游标）
     */
    @Select("""
            SELECT id, run_id, session_id, user_id, step_id, event_type, step_type,
                   title, status, message, cost_time_ms, payload_json
            FROM agent_chat_step
            WHERE run_id = #{runId}
              AND id > #{afterEventId}
            ORDER BY id ASC
            """)
    List<AgentChatStep> selectByRunIdAfterEventId(@Param("runId") String runId,
                                                  @Param("afterEventId") long afterEventId);

    /** 查询指定 run 所属的用户 ID（取该 run 最早一条事件），用于校验拉取者身份。 */
    @Select("""
            SELECT user_id
            FROM agent_chat_step
            WHERE run_id = #{runId}
            ORDER BY id ASC
            LIMIT 1
            """)
    Long selectRunUserId(@Param("runId") String runId);

    /** 查询指定 run 所属的会话唯一编号（取该 run 最早一条事件）。 */
    @Select("""
            SELECT session_id
            FROM agent_chat_step
            WHERE run_id = #{runId}
            ORDER BY id ASC
            LIMIT 1
            """)
    String selectSessionIdByRunId(@Param("runId") String runId);
}
