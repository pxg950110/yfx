package com.yfx.clinical;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 临床专病核心应用启动及健康检查端点测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ClinicalApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    /**
     * 测试业务健康检查端点返回正常状态。
     *
     * @throws Exception 测试执行异常
     */
    @Test
    @DisplayName("业务健康检查接口应返回 UP 状态")
    void healthEndpointReturnsOk() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    /**
     * 测试 Actuator 健康检查端点返回正常状态。
     *
     * @throws Exception 测试执行异常
     */
    @Test
    @DisplayName("Actuator 健康检查端点应返回 UP 状态")
    void actuatorHealthReturnsOk() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
