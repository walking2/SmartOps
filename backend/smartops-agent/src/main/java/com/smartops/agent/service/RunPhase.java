package com.smartops.agent.service;

/**
 * 流式 run 的执行阶段。
 *
 * <p>ROUTING→TOOL→SUMMARY→ANSWER 四个阶段的 ordinal 顺序即执行顺序，
 * 作为首跑与断点续跑共用的驱动依据。CLARIFY_RESUME 是澄清恢复分支的专用标记，
 * 声明为不可续跑（挂起上下文已被消费、无法重放）。</p>
 */
public enum RunPhase {
    ROUTING, TOOL, SUMMARY, ANSWER, CLARIFY_RESUME;

    /**
     * 判断从 entry 阶段进入时，本阶段是否需要执行。
     *
     * <p>用于阶段驱动：仅执行 ordinal 不早于进入点的阶段，从而实现
     * 首跑（entry=ROUTING，全部执行）与续跑（entry=断点，跳过已完成阶段）的统一。</p>
     *
     * @param entry 本次执行的进入阶段
     * @return 本阶段 ordinal 不早于 entry 时返回 true
     */
    public boolean shouldRun(RunPhase entry) {
        return entry.ordinal() <= this.ordinal();
    }
}
