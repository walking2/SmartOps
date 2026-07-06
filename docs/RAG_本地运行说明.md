# SmartOps RAG 本地运行说明

## 架构

- MySQL：文档、版本和分块正文的权威数据源。
- Ollama：运行 qwen3-embedding，生成查询和文档向量。
- Qdrant：保存向量与检索 payload，执行 Cosine 相似度搜索。
- DeepSeek：根据混合检索结果生成最终自然语言回答。

## 启动依赖

1. 安装并启动 Docker Desktop。
2. 在项目根目录执行 docker compose -f docker-compose.rag.yml up -d。
3. 执行 ollama pull qwen3-embedding，然后启动 Ollama。
4. 执行知识库示例数据脚本 sql/07_kb_mock_data.sql。
5. 启动 SmartOps 后调用 POST /api/knowledge/index/rebuild。
6. 使用 /api/agent/chat 测试“供应商付款前需要核对什么？”等语义问题。

## 注意事项

- 本地 Qdrant 默认没有鉴权，只能绑定可信开发环境。
- qwen3-embedding 必须同时用于文档索引和查询向量。
- 更换 Embedding 模型后必须更换 collection 或重建全部索引。
- 索引重建接口在 RBAC 完成后必须限制为知识库管理员使用。
