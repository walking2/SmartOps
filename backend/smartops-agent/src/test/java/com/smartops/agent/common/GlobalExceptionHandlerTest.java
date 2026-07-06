package com.smartops.agent.common;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GlobalExceptionHandler 全局异常处理器的单元测试：验证各类异常到统一响应体与 HTTP 状态码的映射。
 */
class GlobalExceptionHandlerTest {
    // 被测的全局异常处理器实例（无外部依赖，可直接 new）
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    /** 给定业务异常（LLM 调用失败），当处理该异常时，应返回错误码配置的 502 状态与对应错误码。 */
    @Test
    void mapsBusinessExceptionToConfiguredHttpStatus() {
        BusinessException exception = new BusinessException(
                ErrorCode.LLM_CALL_FAILED, "大模型服务暂时不可用");

        ResponseEntity<ApiResponse<Void>> response = handler.handleBusiness(exception);

        assertEquals(502, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("LLM_CALL_FAILED", response.getBody().getCode());
    }

    /** 给定非法参数异常，当处理该异常时，应返回 400 状态、INVALID_ARGUMENT 错误码并透传原始提示信息。 */
    @Test
    void mapsIllegalArgumentToBadRequest() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleBadRequest(new IllegalArgumentException("日期格式错误"));

        assertEquals(400, response.getStatusCode().value());
        assertEquals("INVALID_ARGUMENT", response.getBody().getCode());
        assertEquals("日期格式错误", response.getBody().getMessage());
    }

    /** 给定数据库访问异常，当处理该异常时，应返回 500 状态且不向客户端泄露内部连接串等敏感细节。 */
    @Test
    void hidesDatabaseExceptionDetails() {
        ResponseEntity<ApiResponse<Void>> response = handler.handleDatabase(
                new DataAccessResourceFailureException("jdbc:mysql://private-host/internal"));

        assertEquals(500, response.getStatusCode().value());
        assertEquals("DATABASE_ERROR", response.getBody().getCode());
        assertFalse(response.getBody().getMessage().contains("private-host"));
    }
}
