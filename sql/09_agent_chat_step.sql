USE smartops_agent;

DROP TABLE IF EXISTS agent_chat_step;

CREATE TABLE agent_chat_step (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT 'Stream event ID',
    run_id VARCHAR(128) NOT NULL COMMENT 'One streaming chat run',
    session_id VARCHAR(128) NOT NULL COMMENT 'Conversation ID',
    user_id BIGINT NOT NULL COMMENT 'User ID',
    step_id VARCHAR(128) DEFAULT NULL COMMENT 'Logical step ID',
    event_type VARCHAR(64) NOT NULL COMMENT 'stream event type',
    step_type VARCHAR(64) DEFAULT NULL COMMENT 'logical step type',
    title VARCHAR(255) DEFAULT NULL COMMENT 'step title',
    status VARCHAR(32) DEFAULT NULL COMMENT 'RUNNING/SUCCESS/FAILED/WAITING_USER/CANCELLED',
    message TEXT DEFAULT NULL COMMENT 'user-facing summary',
    cost_time_ms INT DEFAULT NULL COMMENT 'step cost time',
    payload_json JSON DEFAULT NULL COMMENT 'structured event payload',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT 'created time',
    INDEX idx_run_id (run_id),
    INDEX idx_session_id (session_id),
    INDEX idx_user_id (user_id),
    INDEX idx_event_type (event_type),
    INDEX idx_create_time (create_time)
) COMMENT='Streaming chat step events';
