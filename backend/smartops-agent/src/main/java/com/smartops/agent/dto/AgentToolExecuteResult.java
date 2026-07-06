package com.smartops.agent.dto;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

@Data
public class AgentToolExecuteResult {

    /**
     * 工具名称
     */
    private String toolName;

    /**
     * 是否执行成功
     */
    private Boolean success;

    /**
     * 本次工具执行使用的参数快照。
     */
    private Map<String, Object> arguments = new LinkedHashMap<>();

    /**
     * 统一工具业务结果。新代码应优先使用该字段。
     */
    private Object result;

    /**
     * 是否需要用户补充或确认参数。
     */
    private boolean needClarification;

    /**
     * 对外安全错误信息，成功时为空。
     */
    private String errorMessage;

    /**
     * 工具执行耗时，单位毫秒。
     */
    private Long costTimeMs;

    /**
     * 提示信息
     */
    private String message;

    /**
     * 兼容旧接口的工具结果，内容与 result 保持一致。
     *
     * @deprecated 新代码请使用 result。
     */
    @Deprecated
    private Object data;

    /**
     * 同时设置新旧结果字段，避免兼容期内出现数据不一致。
     */
    public void setResult(Object result) {
        this.result = result;
        this.data = result;
    }

    /**
     * 兼容旧调用方设置 data 的场景。
     */
    public void setData(Object data) {
        this.data = data;
        this.result = data;
    }
}
