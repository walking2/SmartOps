USE smartops_agent;

-- 流式对话 run 状态机表：持久化每次流式执行的生命周期、断点阶段与阶段产出，
-- 支撑“错误后续跑（resume）”与“服务重启恢复”。run 状态原先只存在于进程内存
-- （AgentChatStreamRegistry），进程重启即丢失，本表把关键状态落库以便重建。
DROP TABLE IF EXISTS agent_chat_run;

CREATE TABLE agent_chat_run (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键',

    run_id VARCHAR(128) NOT NULL COMMENT '流式 run 唯一编号',
    session_id VARCHAR(128) NOT NULL COMMENT '会话唯一编号',
    user_id BIGINT NOT NULL COMMENT '发起用户ID',
    user_message MEDIUMTEXT NOT NULL COMMENT '本轮用户消息原文（续跑时重建上下文用）',

    status VARCHAR(32) NOT NULL DEFAULT 'RUNNING'
        COMMENT '状态：RUNNING/COMPLETED/FAILED/CANCELLED/WAITING_USER',
    phase VARCHAR(32) NOT NULL DEFAULT 'ROUTING'
        COMMENT '当前/断点阶段：ROUTING/TOOL/SUMMARY/ANSWER/CLARIFY_RESUME（语义=断点续跑进入点）',

    tool_plan_json JSON DEFAULT NULL COMMENT '意图识别产出的工具调用计划（List<LlmToolCall> 序列化）',
    final_answer MEDIUMTEXT DEFAULT NULL COMMENT '总结阶段产出的最终回答（ANSWER 断点续跑用）',

    error_code VARCHAR(64) DEFAULT NULL COMMENT '失败错误码（ErrorCode 枚举名）',
    error_message TEXT DEFAULT NULL COMMENT '失败原因（安全文案）',
    resumable TINYINT NOT NULL DEFAULT 0 COMMENT '失败后是否可续跑：0否，1是',
    attempt INT NOT NULL DEFAULT 1 COMMENT '累计执行次数（首跑=1，每次续跑+1，上限3）',

    finish_time DATETIME DEFAULT NULL COMMENT '进入终态的时间（续跑时效窗口判断用，独立于 update_time）',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_run_id (run_id),
    INDEX idx_session_id (session_id),
    INDEX idx_user_id (user_id),
    INDEX idx_status (status),
    INDEX idx_create_time (create_time)
) COMMENT='Agent流式对话run状态机表';

-- agent_tool_log 增加续跑检查点所需字段：
--   run_id       ：按 run 捞取该次执行已成功的工具结果（同步链路为空）
--   tool_call_id ：与 tool_plan_json 中的调用精确匹配的复用键（重跑会产生同 run 多条日志，按顺序匹配不可靠）
--   result_type  ：结果对象类型全名，续跑时按白名单还原为原始 DTO，保住 instanceof 语义
ALTER TABLE agent_tool_log
    ADD COLUMN run_id VARCHAR(128) DEFAULT NULL COMMENT '所属流式 run 编号（同步链路为空）' AFTER trace_id,
    ADD COLUMN tool_call_id VARCHAR(128) DEFAULT NULL COMMENT '大模型 tool_call_id（续跑复用匹配键）' AFTER run_id,
    ADD COLUMN result_type VARCHAR(255) DEFAULT NULL COMMENT '结果对象类型（续跑反序列化用）' AFTER result_json,
    ADD INDEX idx_run_id (run_id);
