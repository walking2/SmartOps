USE smartops_agent;

DROP TABLE IF EXISTS kb_document_chunk;
DROP TABLE IF EXISTS kb_document_version;
DROP TABLE IF EXISTS kb_document;

CREATE TABLE kb_document (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '文档ID',

    doc_group_id VARCHAR(128) NOT NULL COMMENT '文档组ID，同一份文档不同版本使用同一个docGroupId',
    title VARCHAR(128) NOT NULL COMMENT '文档标题',
    doc_type VARCHAR(32) NOT NULL COMMENT '文档类型：POLICY/PROCESS/RULE/MANUAL/REPORT',
    department VARCHAR(64) DEFAULT NULL COMMENT '所属部门：warehouse/finance/purchase/admin/common',

    permission_code VARCHAR(128) NOT NULL COMMENT '访问该文档所需权限码',
    security_level VARCHAR(32) DEFAULT 'NORMAL' COMMENT '安全等级：PUBLIC/NORMAL/SENSITIVE/CONFIDENTIAL',

    current_version VARCHAR(32) DEFAULT NULL COMMENT '当前生效版本号',
    status VARCHAR(32) DEFAULT 'ACTIVE' COMMENT '文档状态：ACTIVE/INACTIVE/ARCHIVED',

    description VARCHAR(255) DEFAULT NULL COMMENT '文档说明',

    create_user_id BIGINT DEFAULT NULL COMMENT '创建人ID',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_doc_group_id (doc_group_id),
    INDEX idx_doc_type (doc_type),
    INDEX idx_department (department),
    INDEX idx_permission_code (permission_code),
    INDEX idx_status (status)
) COMMENT='知识库文档主表';


CREATE TABLE kb_document_version (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '文档版本ID',

    document_id BIGINT NOT NULL COMMENT '文档ID',
    doc_group_id VARCHAR(128) NOT NULL COMMENT '文档组ID',
    version VARCHAR(32) NOT NULL COMMENT '版本号，例如 v1/v2/v3',
    title VARCHAR(128) NOT NULL COMMENT '文档标题',

    file_name VARCHAR(255) DEFAULT NULL COMMENT '原始文件名',
    file_type VARCHAR(32) DEFAULT NULL COMMENT '文件类型：pdf/docx/txt/md',
    file_path VARCHAR(500) DEFAULT NULL COMMENT '文件存储路径',
    file_size BIGINT DEFAULT 0 COMMENT '文件大小，单位字节',
    file_hash VARCHAR(128) DEFAULT NULL COMMENT '文件哈希，用于判断是否重复上传',

    status VARCHAR(32) DEFAULT 'DRAFT' COMMENT '版本状态：DRAFT/ACTIVE/INACTIVE/ARCHIVED',
    effective_time DATETIME DEFAULT NULL COMMENT '生效时间',
    expired_time DATETIME DEFAULT NULL COMMENT '失效时间',

    parse_status VARCHAR(32) DEFAULT 'PENDING' COMMENT '解析状态：PENDING/SUCCESS/FAILED',
    embedding_status VARCHAR(32) DEFAULT 'PENDING' COMMENT '向量化状态：PENDING/SUCCESS/FAILED',
    chunk_count INT DEFAULT 0 COMMENT '分块数量',

    remark VARCHAR(500) DEFAULT NULL COMMENT '备注',

    create_user_id BIGINT DEFAULT NULL COMMENT '创建人ID',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_document_version (document_id, version),
    INDEX idx_document_id (document_id),
    INDEX idx_doc_group_id (doc_group_id),
    INDEX idx_status (status),
    INDEX idx_effective_time (effective_time),
    INDEX idx_parse_status (parse_status),
    INDEX idx_embedding_status (embedding_status)
) COMMENT='知识库文档版本表';


CREATE TABLE kb_document_chunk (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '文档分块ID',

    document_id BIGINT NOT NULL COMMENT '文档ID',
    version_id BIGINT NOT NULL COMMENT '文档版本ID',
    doc_group_id VARCHAR(128) NOT NULL COMMENT '文档组ID',

    chunk_index INT NOT NULL COMMENT '分块序号',
    chunk_title VARCHAR(255) DEFAULT NULL COMMENT '分块标题',
    chunk_text TEXT NOT NULL COMMENT '分块文本内容',

    token_count INT DEFAULT 0 COMMENT '分块token数量估算',
    chunk_hash VARCHAR(128) DEFAULT NULL COMMENT '分块内容哈希',

    vector_collection VARCHAR(128) DEFAULT NULL COMMENT '向量库集合名称',
    vector_id VARCHAR(128) DEFAULT NULL COMMENT '向量库中的向量ID',
    embedding_model VARCHAR(128) DEFAULT NULL COMMENT 'Embedding模型名称',

    permission_code VARCHAR(128) NOT NULL COMMENT '访问该分块所需权限码',
    department VARCHAR(64) DEFAULT NULL COMMENT '所属部门',
    security_level VARCHAR(32) DEFAULT 'NORMAL' COMMENT '安全等级',
    version VARCHAR(32) NOT NULL COMMENT '版本号',
    status VARCHAR(32) DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/INACTIVE/ARCHIVED',

    source_page INT DEFAULT NULL COMMENT '来源页码',
    source_section VARCHAR(255) DEFAULT NULL COMMENT '来源章节',
    metadata_json JSON DEFAULT NULL COMMENT '扩展metadata',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_version_chunk (version_id, chunk_index),
    INDEX idx_document_id (document_id),
    INDEX idx_version_id (version_id),
    INDEX idx_doc_group_id (doc_group_id),
    INDEX idx_permission_code (permission_code),
    INDEX idx_status (status),
    INDEX idx_vector_id (vector_id),
    INDEX idx_chunk_hash (chunk_hash)
) COMMENT='知识库文档分块表';