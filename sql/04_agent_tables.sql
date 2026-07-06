USE smartops_agent;

DROP TABLE IF EXISTS agent_action_draft;
DROP TABLE IF EXISTS agent_tool_log;
DROP TABLE IF EXISTS agent_chat_message;
DROP TABLE IF EXISTS agent_chat_session;

CREATE TABLE agent_chat_session (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '会话ID',

    session_id VARCHAR(128) NOT NULL COMMENT '会话唯一编号',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    title VARCHAR(128) DEFAULT NULL COMMENT '会话标题',
    business_scene VARCHAR(64) DEFAULT 'GENERAL' COMMENT '业务场景：GENERAL/RAG/TOOL/MIXED',

    status VARCHAR(32) DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/CLOSED/DELETED',
    last_message_time DATETIME DEFAULT NULL COMMENT '最后消息时间',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_session_id (session_id),
    INDEX idx_user_id (user_id),
    INDEX idx_status (status),
    INDEX idx_last_message_time (last_message_time)
) COMMENT='Agent对话会话表';


CREATE TABLE agent_chat_message (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '消息ID',

    session_id VARCHAR(128) NOT NULL COMMENT '会话唯一编号',
    user_id BIGINT DEFAULT NULL COMMENT '用户ID',
    role VARCHAR(32) NOT NULL COMMENT '消息角色：USER/ASSISTANT/SYSTEM/TOOL',
    message_type VARCHAR(32) DEFAULT 'CHAT' COMMENT '消息类型：CHAT/RAG/TOOL/MIXED/CLARIFICATION',

    content MEDIUMTEXT NOT NULL COMMENT '消息内容',
    metadata_json JSON DEFAULT NULL COMMENT '消息扩展信息',

    model_name VARCHAR(128) DEFAULT NULL COMMENT '模型名称',
    prompt_tokens INT DEFAULT 0 COMMENT '输入token数',
    completion_tokens INT DEFAULT 0 COMMENT '输出token数',
    total_tokens INT DEFAULT 0 COMMENT '总token数',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    INDEX idx_session_id (session_id),
    INDEX idx_user_id (user_id),
    INDEX idx_role (role),
    INDEX idx_message_type (message_type),
    INDEX idx_create_time (create_time)
) COMMENT='Agent对话消息表';


CREATE TABLE agent_tool_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '工具调用日志ID',

    trace_id VARCHAR(128) NOT NULL COMMENT '链路追踪ID',
    session_id VARCHAR(128) DEFAULT NULL COMMENT '会话唯一编号',
    message_id BIGINT DEFAULT NULL COMMENT '关联消息ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',

    user_question MEDIUMTEXT DEFAULT NULL COMMENT '用户原始问题',
    tool_name VARCHAR(128) NOT NULL COMMENT '工具名称',
    tool_type VARCHAR(32) NOT NULL COMMENT '工具类型：QUERY/WRITE_DRAFT/WRITE_CONFIRM',
    permission_code VARCHAR(128) DEFAULT NULL COMMENT '调用该工具所需权限码',
    permission_passed TINYINT DEFAULT 0 COMMENT '是否通过权限校验：0否，1是',

    request_params JSON DEFAULT NULL COMMENT '大模型提取的原始参数',
    normalized_params JSON DEFAULT NULL COMMENT '后端标准化后的参数',

    execute_status VARCHAR(32) DEFAULT 'PENDING' COMMENT '执行状态：PENDING/SUCCESS/NEED_CLARIFICATION/FAILED/DENIED',
    result_summary TEXT DEFAULT NULL COMMENT '结果摘要',
    result_json JSON DEFAULT NULL COMMENT '结构化结果JSON',
    error_message TEXT DEFAULT NULL COMMENT '错误信息',

    cost_time_ms INT DEFAULT 0 COMMENT '耗时毫秒',
    model_name VARCHAR(128) DEFAULT NULL COMMENT '模型名称',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    INDEX idx_trace_id (trace_id),
    INDEX idx_session_id (session_id),
    INDEX idx_user_id (user_id),
    INDEX idx_tool_name (tool_name),
    INDEX idx_execute_status (execute_status),
    INDEX idx_create_time (create_time)
) COMMENT='Agent工具调用日志表';


CREATE TABLE agent_action_draft (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '操作草稿ID',

    draft_no VARCHAR(128) NOT NULL COMMENT '草稿编号',
    session_id VARCHAR(128) DEFAULT NULL COMMENT '会话唯一编号',
    message_id BIGINT DEFAULT NULL COMMENT '关联消息ID',
    user_id BIGINT NOT NULL COMMENT '创建用户ID',

    action_type VARCHAR(64) NOT NULL COMMENT '操作类型：STOCK_ADJUST/PURCHASE_CREATE/PAYMENT_CONFIRM',
    tool_name VARCHAR(128) NOT NULL COMMENT '来源工具名称',
    permission_code VARCHAR(128) DEFAULT NULL COMMENT '执行该操作所需权限码',

    status VARCHAR(32) DEFAULT 'DRAFT' COMMENT '状态：DRAFT/PENDING_CONFIRM/CONFIRMED/EXECUTED/CANCELLED/EXPIRED/FAILED',

    before_data_json JSON DEFAULT NULL COMMENT '操作前数据',
    after_data_json JSON DEFAULT NULL COMMENT '操作后数据',
    change_summary TEXT DEFAULT NULL COMMENT '变更摘要',
    risk_warning TEXT DEFAULT NULL COMMENT '风险提示',

    confirm_required TINYINT DEFAULT 1 COMMENT '是否需要人工确认：0否，1是',
    confirmed_by BIGINT DEFAULT NULL COMMENT '确认人ID',
    confirmed_time DATETIME DEFAULT NULL COMMENT '确认时间',
    executed_time DATETIME DEFAULT NULL COMMENT '执行时间',
    expire_time DATETIME DEFAULT NULL COMMENT '草稿过期时间',

    error_message TEXT DEFAULT NULL COMMENT '执行失败原因',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_draft_no (draft_no),
    INDEX idx_session_id (session_id),
    INDEX idx_user_id (user_id),
    INDEX idx_action_type (action_type),
    INDEX idx_status (status),
    INDEX idx_create_time (create_time)
) COMMENT='Agent操作草稿表';
