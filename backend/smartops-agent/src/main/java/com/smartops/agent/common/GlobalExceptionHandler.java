package com.smartops.agent.common;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Global API exception mapping.
 *
 * Static resource 404s such as /favicon.ico are handled separately so they do not pollute the error log.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 捕获业务异常（BusinessException）。
     * 按异常携带的 ErrorCode 返回对应 HTTP 状态，消息为业务方设置的安全提示。
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException exception) {
        ErrorCode code = exception.getErrorCode();
        return ResponseEntity.status(code.getHttpStatus())
                .body(ApiResponse.fail(code, exception.getMessage()));
    }

    /**
     * 捕获 Spring Security 认证异常（如登录时账号密码错误）。
     * 统一返回 401 + UNAUTHORIZED，不区分"用户不存在"和"密码错误"，避免账号枚举。
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthentication(AuthenticationException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.fail(ErrorCode.UNAUTHORIZED, "用户名或密码错误"));
    }

    /**
     * 捕获代码中主动抛出的非法参数异常（IllegalArgumentException）。
     * 返回 400 + INVALID_ARGUMENT，消息为异常原始信息。
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCode.INVALID_ARGUMENT, exception.getMessage()));
    }

    /**
     * 捕获参数校验类异常：@Valid 校验失败、约束校验失败、请求体 JSON 解析失败。
     * 统一返回 400 + INVALID_ARGUMENT 的默认提示，不回传框架内部的校验细节。
     */
    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            ConstraintViolationException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleValidation(Exception exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCode.INVALID_ARGUMENT,
                        ErrorCode.INVALID_ARGUMENT.getDefaultMessage()));
    }

    /**
     * 捕获 Spring 数据访问异常（DataAccessException，如 SQL 执行失败、连接异常）。
     * 记录 error 日志后返回 500 + DATABASE_ERROR 的默认提示，避免泄露 SQL 细节。
     */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiResponse<Void>> handleDatabase(DataAccessException exception) {
        log.error("数据库访问异常", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail(ErrorCode.DATABASE_ERROR,
                        ErrorCode.DATABASE_ERROR.getDefaultMessage()));
    }

    /**
     * 捕获静态资源 404（NoResourceFoundException，典型如浏览器自动请求 /favicon.ico）。
     * 仅记录 debug 日志并返回空 404，不走统一错误结构，避免污染错误日志。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Void> handleNoResource(NoResourceFoundException exception) {
        if (exception.getResourcePath() != null && exception.getResourcePath().endsWith("favicon.ico")) {
            log.debug("Ignore missing favicon request: {}", exception.getResourcePath());
        } else {
            log.debug("Static resource not found: {}", exception.getResourcePath());
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }

    /**
     * 兜底处理器：捕获所有未被上方处理器覆盖的异常。
     * 记录 error 日志后返回 500 + INTERNAL_ERROR 的默认提示，对外不暴露任何内部细节。
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception exception) {
        log.error("未处理的服务异常", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail(ErrorCode.INTERNAL_ERROR,
                        ErrorCode.INTERNAL_ERROR.getDefaultMessage()));
    }
}