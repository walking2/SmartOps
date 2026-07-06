package com.smartops.agent.mapper;

import com.smartops.agent.domain.AgentChatRun;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/**
 * Agent 流式 run 状态机持久化接口。SQL 定义在 resources/mapper/AgentChatRunMapper.xml 中。
 *
 * <p>状态推进类写操作均带条件（status='RUNNING'）以防迟到写入覆盖终态；
 * {@link #tryAcquireForResume} 用条件 UPDATE 实现续跑的乐观锁抢占。</p>
 */
@Mapper
public interface AgentChatRunMapper {
    /** 创建一条 RUNNING/ROUTING 的 run 记录，自增主键回填 run.id。 */
    int insert(AgentChatRun run);

    /** 按 run_id 查询 run 记录。 */
    AgentChatRun selectByRunId(@Param("runId") String runId);

    /**
     * 阶段推进：仅 RUNNING 状态可写；toolPlanJson/finalAnswer 传 null 时保留原值。
     *
     * @return 影响行数（0 表示 run 已非 RUNNING，写入被忽略）
     */
    int updatePhase(@Param("runId") String runId, @Param("phase") String phase,
                    @Param("toolPlanJson") String toolPlanJson, @Param("finalAnswer") String finalAnswer);

    /** 标记终态（COMPLETED/WAITING_USER/CANCELLED），仅对 RUNNING 生效。 */
    int markTerminal(@Param("runId") String runId, @Param("status") String status);

    /** 标记失败并记录错误码/原因/是否可续跑，仅对 RUNNING 生效。 */
    int markFailed(@Param("runId") String runId, @Param("errorCode") String errorCode,
                   @Param("errorMessage") String errorMessage, @Param("resumable") boolean resumable);

    /**
     * 乐观锁抢占续跑：FAILED→RUNNING 且 attempt+1，同时校验可续跑/次数上限/时效窗口。
     *
     * @param maxAttempt         次数上限（attempt 必须小于该值才能抢占）
     * @param earliestFinishTime 允许续跑的最早失败时间（finish_time 需不早于此）
     * @return 影响行数（0 表示状态不符/并发冲突/超次数/已过期，抢占失败）
     */
    int tryAcquireForResume(@Param("runId") String runId, @Param("maxAttempt") int maxAttempt,
                            @Param("earliestFinishTime") LocalDateTime earliestFinishTime);

    /** 僵尸 run 检测：数据库 RUNNING 但进程内存已无此 run，标记为可续跑的 FAILED。 */
    int markInterrupted(@Param("runId") String runId, @Param("errorCode") String errorCode,
                        @Param("errorMessage") String errorMessage);
}
