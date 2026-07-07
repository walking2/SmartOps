# SmartOps · 企业智能运营 Agent 平台

> 一个围绕「自然语言问答 → Agent 自动调用业务工具 → 知识库检索 → 权限控制 → 全过程可追踪」的企业级智能运营平台。业务场景为生鲜运营（库存 / 采购 / 供应商 / 中转站 / 损耗 / 预警）。

不是普通的 CRUD 系统：用户用一句话提问，系统自动判断是否需要调用工具、提取参数、执行查询、处理歧义澄清，并以流式步骤实时展示推理过程；失败可从断点续跑，全链路带权限控制与会话持久化。

---

## ✨ 能力亮点

| 能力 | 说明 |
|---|---|
| **Agent 工具编排** | DeepSeek Function Call 驱动「意图识别 → 工具执行 → 结果总结」闭环，8 个业务工具 `@Component` 即插即用、零配置注册 |
| **多轮歧义澄清** | 菜品别名标准化（西红柿→番茄）；名称多义时暂停并返回候选项，下一轮用户确认后精准恢复原工具调用 |
| **多工具联合分析** | `analyze_operation_status` 一次调用聚合库存预警/损耗/采购/应付款/中转站五个子域，逐子域权限校验 + 无权降级 + 故障隔离 |
| **流式步骤 + 断点续跑** | SSE 实时推送每一步（意图识别/工具/总结/答案分片）；服务端出错或重启后可从断点续跑，复用已成功的工具结果 |
| **RAG 知识库问答** | Ollama Embedding + Qdrant 向量检索，答案带可追溯知识来源引用 |
| **RBAC 权限控制** | JWT 无状态认证，工具级 `permissionCode` 真实校验，统一 401/403，数据按登录用户隔离 |
| **会话持久化 + 历史回放** | 会话/消息/工具日志/流式步骤/run 状态全落库，前端可列出、切换、回放、软删除历史会话 |
| **全链路可追踪** | 每次工具调用、每个流式事件、每个 run 的生命周期都有独立落库，支撑审计与故障定位 |

---

## 🧱 技术栈

- **后端**：Java 21 · Spring Boot 3.5.16 · MyBatis（XML）· MySQL
- **安全**：Spring Security · OAuth2 Resource Server · JWT
- **LLM**：DeepSeek Chat Completion（Function Call，模型 `deepseek-v4-pro`）
- **RAG**：Qdrant 向量库 · Ollama Embedding（`qwen3-embedding:0.6b`）
- **前端**：零依赖原生静态单页（`fetch` + `ReadableStream` 手写 SSE 消费）
- **测试**：JUnit 5 · Mockito · Spring Security Test（78 个测试，离线可跑）

---

## 🗺️ 架构

### 分层结构

```mermaid
flowchart TB
  subgraph Client["前端 · 原生静态单页"]
    UI["聊天界面 / 会话历史侧栏 / 流式步骤流"]
  end
  subgraph Ctrl["控制层 Controller"]
    Auth["AuthController 登录"]
    Chat["AgentChatController 对话/流式/会话"]
  end
  subgraph Core["Agent 编排层 Service"]
    Sync["AgentChatService · 同步对话"]
    Stream["AgentChatStreamService · 流式/续跑"]
    Clar["AgentClarificationService · 歧义澄清"]
    Conv["AgentConversationService · 会话持久化"]
    Run["AgentChatRunService · run 状态机"]
  end
  subgraph Tools["工具层"]
    Reg["AgentToolRegistry 注册中心"]
    Exec["AgentToolExecuteService 统一执行+权限校验"]
    T["8 个业务工具"]
  end
  subgraph Ext["外部依赖"]
    LLM["DeepSeek Function Call"]
    QD[("Qdrant 向量库")]
    OL["Ollama Embedding"]
  end
  subgraph DB["MySQL"]
    dbmodel["业务表 / RBAC / 会话·消息·步骤·run·工具日志 / 知识库"]
  end

  UI -->|JWT| Chat
  UI --> Auth
  Chat --> Sync
  Chat --> Stream
  Sync --> Reg
  Stream --> Reg
  Reg --> Exec --> T
  Stream --> Clar
  Stream --> Conv
  Stream --> Run
  Sync -->|意图识别/总结| LLM
  Stream -->|意图识别/总结| LLM
  T -->|知识检索| QD
  QD <--> OL
  Exec --> DB
  Auth --> DB
```

### 流式对话时序（含续跑）

```mermaid
sequenceDiagram
  participant U as 前端
  participant C as Controller
  participant S as StreamService
  participant R as Registry(内存)
  participant L as DeepSeek
  participant DB as MySQL

  U->>C: POST /chat/stream (JWT)
  C->>S: startStream
  S->>DB: 落 run 记录(RUNNING/ROUTING)
  S->>R: createRun + 提交异步任务
  C-->>U: SSE 连接(runId)
  Note over S: 异步线程内执行四阶段
  S->>L: 意图识别(ROUTING)
  S-->>U: step: 意图识别 SUCCESS
  S->>S: 执行工具(TOOL) + 落工具日志
  S-->>U: step: 工具 SUCCESS
  S->>L: 结果总结(SUMMARY)
  S-->>U: step: 总结 SUCCESS
  S-->>U: answer_delta × N + answer_completed
  S->>DB: 标记 run COMPLETED
  S-->>U: run_completed
  Note over S,DB: 若中途失败 → 标 FAILED + resumable<br/>前端「继续」→ POST /resume<br/>从断点阶段复用已成功结果续跑
```

---

## 🧰 8 个业务工具

| 工具名 | 作用 | 权限码 |
|---|---|---|
| `query_current_stock` | 当前库存查询（支持别名标准化 + 歧义澄清） | `tool.stock.query` |
| `query_stock_warning` | 库存预警（低/高库存） | `tool.stock.query` |
| `query_purchase_summary` | 采购汇总 | `tool.purchase.query` |
| `query_supplier_payable` | 供应商应付款 | `tool.finance.unpaid.query` |
| `query_transfer_station_stock` | 中转站库存流转与收款 | `tool.transfer.query` |
| `analyze_damage_loss` | 损耗分析（仓库 + 中转站） | `tool.loss.query` |
| `query_knowledge_base` | 知识库 RAG 检索 | `kb.employee.read` |
| `analyze_operation_status` | **多工具联合运营分析**（聚合上述五类查询） | `tool.operation.analyze` |

---

## 🔌 主要接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/login` | 登录，返回 JWT |
| POST | `/api/agent/chat` | 同步对话 |
| POST | `/api/agent/chat/stream` | 发起流式对话（SSE） |
| GET | `/api/agent/chat/stream/{runId}` | 断线重连（`Last-Event-ID` / `afterEventId`） |
| POST | `/api/agent/chat/stream/{runId}/cancel` | 取消运行 |
| POST | `/api/agent/chat/stream/{runId}/resume` | **断点续跑失败的 run** |
| GET | `/api/agent/sessions` | 会话列表（最近 50） |
| GET | `/api/agent/sessions/{id}/messages` | 会话历史消息 |
| DELETE | `/api/agent/sessions/{id}` | 软删除会话 |
| POST | `/api/agent/tools/execute` | 直接执行工具（调试） |
| POST | `/api/knowledge/index/rebuild` | 重建向量索引（需管理员） |
| GET | `/health` | 健康检查 |

---

## 🚀 本地运行

### 前置依赖

1. **MySQL**（库名 `smartops_agent`）——按顺序执行 `sql/00` → `sql/11` 初始化表结构与演示数据。
2. **Qdrant**（向量库）——`docker compose -f docker-compose.rag.yml up -d` 一键启动。
3. **Ollama**（Embedding，端口 11434）——`ollama pull qwen3-embedding:0.6b`。
4. **DeepSeek API Key**——配置到 `backend/smartops-agent/src/main/resources/application.yaml`（建议改用环境变量注入，勿提交明文）。

### 启动

```bash
cd backend/smartops-agent
./mvnw spring-boot:run
```

浏览器打开 `http://localhost:8080/`。

### 演示账号（初始密码 `SmartOps@123`，见 `sql/08`）

| 账号 | 角色 | 可见能力 |
|---|---|---|
| `admin` | 管理员 | 全部 |
| `boss01` | 管理层 | 全部经营数据 + 运营综合分析 |
| `warehouse01` | 仓库 | 库存 / 损耗 / 中转站 |
| `finance01` | 财务 | 应付款 |
| `purchase01` | 采购 | 采购 |

### 测试

```bash
cd backend/smartops-agent
./mvnw test        # 78 个测试，离线可跑，无需 MySQL
```

---

## 📁 目录结构

```
smartops-agent/
├── backend/smartops-agent/       # Spring Boot 后端
│   └── src/main/java/com/smartops/agent/
│       ├── agent/                # 工具框架 + 8 个业务工具
│       ├── controller/           # REST + SSE 接口
│       ├── service/              # Agent 编排、流式、续跑、会话、RAG
│       ├── deepseek/             # DeepSeek Function Call 对接
│       ├── rag/                  # Ollama Embedding + Qdrant
│       ├── security/             # JWT + RBAC
│       ├── mapper/ + resources/mapper/  # MyBatis
│       └── resources/static/     # 原生静态前端
├── sql/                          # 分层建库脚本 00~11
├── docs/                         # 开发计划书 / 演示脚本 / 简历描述
└── docker-compose.rag.yml        # Qdrant
```

---

## 📌 已知边界

- 流式答案为「生成完再分片」模拟打字机，非上游真 token 流。
- run 状态机为单实例假设；多实例部署需引入分布式锁。
- DeepSeek API Key 当前为明文配置，生产前应改环境变量。

更多规划与进度见 [`docs/`](docs/) 下的开发计划书。
