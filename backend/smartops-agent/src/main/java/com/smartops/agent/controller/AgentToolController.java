package com.smartops.agent.controller;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.common.ApiResponse;
import com.smartops.agent.dto.AgentToolExecuteRequest;
import com.smartops.agent.dto.AgentToolExecuteResult;
import com.smartops.agent.service.AgentToolExecuteService;
import com.smartops.agent.security.CurrentUserService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Agent 工具管理接口。
 *
 * 提供工具列表查询与手动执行能力，主要面向开发调试场景，
 * 便于在不经过 LLM 的情况下直接验证单个工具的行为。
 */
@RestController
@RequestMapping("/api/agent/tools")
public class AgentToolController {

    /** Agent 工具注册中心，提供当前系统所有可用工具定义。 */
    private final AgentToolRegistry agentToolRegistry;

    /** Agent 工具执行服务，根据工具名称和参数定位并执行工具。 */
    private final AgentToolExecuteService agentToolExecuteService;

    /** 当前登录用户服务，用于获取执行者身份。 */
    private final CurrentUserService currentUserService;

    public AgentToolController(
            AgentToolRegistry agentToolRegistry,
            AgentToolExecuteService agentToolExecuteService,
            CurrentUserService currentUserService
    ) {
        this.agentToolRegistry = agentToolRegistry;
        this.agentToolExecuteService = agentToolExecuteService;
        this.currentUserService = currentUserService;
    }

    /**
     * 查看当前系统支持的 Agent 工具
     *
     * @return 所有已注册工具的定义列表（名称、描述、参数结构）
     */
    @GetMapping
    public ApiResponse<List<AgentToolDefinition>> listTools() {
        return ApiResponse.success(agentToolRegistry.getAvailableTools());
    }

    /**
     * 手动执行工具，用于开发阶段测试
     *
     * @param request 工具执行请求（工具名称 + 参数）
     * @return 工具执行结果
     */
    @PostMapping("/execute")
    public ApiResponse<AgentToolExecuteResult> executeTool(
            @RequestBody AgentToolExecuteRequest request
    ) {
        // 强制以当前登录用户身份执行，防止请求体伪造他人 userId
        request.setUserId(currentUserService.getUserId());
        AgentToolExecuteResult result = agentToolExecuteService.execute(request);
        return ApiResponse.success(result);
    }
}