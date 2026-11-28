package com.yfx.clinical.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * 全局统一异常处理通知组件。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 默认构造方法。
     */
    public GlobalExceptionHandler() {
    }

    /**
     * 捕获非法参数异常并返回 HTTP 400 Bad Request。
     *
     * @param ex 捕获到的 IllegalArgumentException 异常
     * @return 包含错误详情的响应实体
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleIllegalArgumentException(IllegalArgumentException ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : "请求参数不合法";
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", message));
    }

    /**
     * 捕获 Spring 响应状态异常并返回对应的 HTTP 状态码与错误信息。
     *
     * @param ex 捕获到的 ResponseStatusException 异常
     * @return 包含错误详情的响应实体
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleResponseStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("error", message));
    }
}
