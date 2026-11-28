package com.yfx.clinical.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 服务健康检查 REST 控制器。
 */
@RestController
@RequestMapping("/api/clinical/v1")
public class HealthController {

    /**
     * 默认构造方法。
     */
    public HealthController() {
    }

    /**
     * 查询服务健康状态。
     *
     * @return 包含服务运行状态与服务名称的响应 Map
     */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "core-service");
    }
}
