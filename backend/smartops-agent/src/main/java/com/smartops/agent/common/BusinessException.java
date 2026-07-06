package com.smartops.agent.common;

import lombok.Getter;

/**
 * 可安全返回给调用方的业务异常。
 */
@Getter
public class BusinessException extends RuntimeException {
    /** 关联的对外错误码，决定 HTTP 状态和错误标识。 */
    private final ErrorCode errorCode;

    /**
     * 使用错误码的默认提示信息构造异常。
     *
     * @param errorCode 错误码
     */
    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    /**
     * 使用自定义提示信息构造异常。
     *
     * @param errorCode   错误码
     * @param safeMessage 可安全暴露给调用方的提示信息（不含内部实现细节）
     */
    public BusinessException(ErrorCode errorCode, String safeMessage) {
        super(safeMessage);
        this.errorCode = errorCode;
    }
}
