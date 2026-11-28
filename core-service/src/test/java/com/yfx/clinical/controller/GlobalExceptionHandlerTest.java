package com.yfx.clinical.controller;

import com.yfx.clinical.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 全局异常处理器单元测试。
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    /**
     * 验证捕获非法参数异常时返回 400 状态码及错误提示。
     */
    @Test
    @DisplayName("捕获非法参数异常应返回 400 状态码及错误提示")
    void handlesIllegalArgumentException() {
        ResponseEntity<Map<String, String>> response =
                handler.handleIllegalArgumentException(new IllegalArgumentException("测试非法参数"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error")).isEqualTo("测试非法参数");
    }

    /**
     * 验证非法参数异常无具体消息时返回默认错误提示。
     */
    @Test
    @DisplayName("非法参数异常消息为空时应返回默认提示")
    void handlesIllegalArgumentExceptionWithNullMessage() {
        ResponseEntity<Map<String, String>> response =
                handler.handleIllegalArgumentException(new IllegalArgumentException());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error")).isEqualTo("请求参数不合法");
    }

    /**
     * 验证捕获响应状态异常时返回对应的 HTTP 状态码与原因描述。
     */
    @Test
    @DisplayName("捕获响应状态异常应返回对应 HTTP 状态码与原因描述")
    void handlesResponseStatusException() {
        ResponseEntity<Map<String, String>> response =
                handler.handleResponseStatusException(new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到目标实体"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error")).isEqualTo("未找到目标实体");
    }

    /**
     * 验证捕获响应状态异常且 reason 和 message 均为空时不会 NPE 并返回默认提示。
     */
    @Test
    @DisplayName("捕获响应状态异常且 reason 与 message 均为空时应返回默认提示")
    void handlesResponseStatusExceptionWithNullReasonAndMessage() {
        ResponseStatusException mockEx = Mockito.mock(ResponseStatusException.class);
        Mockito.when(mockEx.getStatusCode()).thenReturn(HttpStatus.INTERNAL_SERVER_ERROR);
        Mockito.when(mockEx.getReason()).thenReturn(null);
        Mockito.when(mockEx.getMessage()).thenReturn(null);

        ResponseEntity<Map<String, String>> response = handler.handleResponseStatusException(mockEx);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error")).isEqualTo("请求处理失败");
    }

    /**
     * 验证捕获参数校验异常时返回 400 状态码并拼接字段错误信息。
     */
    @Test
    @DisplayName("捕获参数校验异常应返回 400 状态码并包含拼接的字段错误提示")
    void handlesMethodArgumentNotValidExceptionWithFieldErrors() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "createTarget");
        bindingResult.addError(new FieldError("createTarget", "name", "名称不能为空"));
        bindingResult.addError(new FieldError("createTarget", "code", "编码格式错误"));
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(null, bindingResult);

        ResponseEntity<Map<String, String>> response = handler.handleMethodArgumentNotValidException(ex);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error"))
                .contains("name: 名称不能为空")
                .contains("code: 编码格式错误");
    }

    /**
     * 验证捕获参数校验异常且无字段错误时返回默认提示。
     */
    @Test
    @DisplayName("捕获参数校验异常且无字段错误时应返回默认校验失败提示")
    void handlesMethodArgumentNotValidExceptionWithEmptyErrors() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "emptyTarget");
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(null, bindingResult);

        ResponseEntity<Map<String, String>> response = handler.handleMethodArgumentNotValidException(ex);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error")).isEqualTo("请求参数校验失败");
    }
}
