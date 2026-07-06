package com.smartops.agent.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 服务健康检查接口。
 *
 * 无需登录即可访问，供负载均衡、监控探活及部署验证使用。
 */
@RestController
public class HealthController {

    /**
     * 健康检查接口。
     *
     * @return 固定的存活状态信息（status=ok）
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "ok",
                "message", "SmartOps Agent backend is running"
        );
    }
}