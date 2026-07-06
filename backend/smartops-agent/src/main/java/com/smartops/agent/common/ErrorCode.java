package com.smartops.agent.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 对外错误码目录。错误码保持稳定，前端不需要依赖易变化的中文提示。
 */
@Getter
public enum ErrorCode {
    /** 请求参数校验失败或格式非法（400）。 */
    INVALID_ARGUMENT(HttpStatus.BAD_REQUEST, "请求参数不正确"),
    /** 未登录或登录凭证已失效（401）。 */
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "请先登录或登录状态已过期"),
    /** 已登录但无权访问目标资源（403）。 */
    FORBIDDEN(HttpStatus.FORBIDDEN, "无权访问该资源"),
    /** 请求的 Agent 工具未注册（404）。 */
    TOOL_NOT_FOUND(HttpStatus.NOT_FOUND, "工具不存在"),
    /** 调用大模型服务（如 DeepSeek）失败（502）。 */
    LLM_CALL_FAILED(HttpStatus.BAD_GATEWAY, "大模型服务调用失败"),
    /** 数据库访问异常（500）。 */
    DATABASE_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "数据访问失败"),
    /** 未分类的服务端内部错误，兜底错误码（500）。 */
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "服务暂时不可用，请稍后重试"),
    /** 流式会话被用户主动取消（409）。 */
    RUN_CANCELLED(HttpStatus.CONFLICT, "流式会话已取消"),
    /** 流式会话当前不满足续跑条件（409）。 */
    RUN_NOT_RESUMABLE(HttpStatus.CONFLICT, "该流式会话当前不可续跑");

    /** 该错误码对应的 HTTP 状态码。 */
    private final HttpStatus httpStatus;

    /** 默认的中文提示信息，未提供自定义消息时使用。 */
    private final String defaultMessage;

    ErrorCode(HttpStatus httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }
}
