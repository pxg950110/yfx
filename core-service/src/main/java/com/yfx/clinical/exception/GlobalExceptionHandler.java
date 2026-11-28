package com.yfx.clinical.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * 全局统一异常处理通知组件。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String DEFAULT_BAD_REQUEST_MESSAGE = "请求参数不合法";
    private static final String DEFAULT_RESPONSE_STATUS_MESSAGE = "请求处理失败";
    private static final String DEFAULT_VALIDATION_ERROR_MESSAGE = "参数格式错误";
    private static final String DEFAULT_VALIDATION_FAILURE_MESSAGE = "请求参数校验失败";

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
        String message = ex.getMessage() != null ? ex.getMessage() : DEFAULT_BAD_REQUEST_MESSAGE;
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
        String message = ex.getReason() != null ? ex.getReason() : (ex.getMessage() != null ? ex.getMessage() : DEFAULT_RESPONSE_STATUS_MESSAGE);
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("error", message));
    }

    /**
     * 捕获参数校验异常并返回 HTTP 400 Bad Request 与统一错误消息结构。
     *
     * @param ex 捕获到的 MethodArgumentNotValidException 异常
     * @return 包含错误详情的响应实体
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleMethodArgumentNotValidException(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + (fe.getDefaultMessage() != null ? fe.getDefaultMessage() : DEFAULT_VALIDATION_ERROR_MESSAGE))
                .collect(Collectors.joining("; "));
        if (message.isBlank()) {
            message = DEFAULT_VALIDATION_FAILURE_MESSAGE;
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", message));
    }
}
