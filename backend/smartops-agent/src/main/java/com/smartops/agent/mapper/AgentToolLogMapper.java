package com.smartops.agent.mapper;

import com.smartops.agent.domain.AgentToolLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** Agent 工具日志持久化接口。SQL 定义在 resources/mapper/AgentToolLogMapper.xml 中。 */
@Mapper
public interface AgentToolLogMapper {
    /** 工具执行前写入一条 PENDING 日志（记录请求快照），自增主键回填到 log.id。 */
    int insert(AgentToolLog log);

    /** 工具执行结束后按 id 更新执行状态、结果、错误信息和耗时字段。 */
    int updateExecutionResult(AgentToolLog log);

    /** 查询指定 run 已成功、且带 tool_call_id 的工具日志，按 id 升序（续跑复用用）。 */
    List<AgentToolLog> selectSuccessByRunId(@Param("runId") String runId);
}
