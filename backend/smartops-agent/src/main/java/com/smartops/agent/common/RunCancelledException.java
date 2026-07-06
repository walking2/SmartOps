package com.smartops.agent.common;

/**
 * 流式 run 协作式取消的专用信号异常。
 *
 * <p>由取消检查点在发现取消标记时抛出，编排层据异常类型识别并按 CANCELLED 收尾，
 * 取代原先“错误码 INVALID_ARGUMENT + 固定中文串”的脆弱判定方式。</p>
 */
public class RunCancelledException extends BusinessException {
    public RunCancelledException() {
        super(ErrorCode.RUN_CANCELLED);
    }
}
