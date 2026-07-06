package com.smartops.agent.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一 API 响应包装。
 *
 * 所有 REST 接口均以该结构返回，前端根据 success / code 判断结果，
 * 业务数据统一放在 data 字段中。
 *
 * @param <T> 业务数据类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {

    /** 请求是否成功。 */
    private boolean success;

    /** 结果码：成功固定为 SUCCESS，失败为 ErrorCode 枚举名。 */
    private String code;

    /** 提示信息，可直接展示给用户。 */
    private String message;

    /** 业务数据，失败时为 null。 */
    private T data;

    /**
     * 构造成功响应。
     *
     * @param data 业务数据
     * @return 成功响应
     */
    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(true, "SUCCESS", "操作成功", data);
    }

    /**
     * 构造失败响应，错误码默认为 INTERNAL_ERROR。
     *
     * @param message 失败提示信息
     * @return 失败响应
     */
    public static <T> ApiResponse<T> fail(String message) {
        return fail(ErrorCode.INTERNAL_ERROR, message);
    }

    /**
     * 构造指定错误码的失败响应。
     *
     * @param errorCode 错误码
     * @param message   失败提示信息
     * @return 失败响应
     */
    public static <T> ApiResponse<T> fail(ErrorCode errorCode, String message) {
        return new ApiResponse<>(false, errorCode.name(), message, null);
    }
}
