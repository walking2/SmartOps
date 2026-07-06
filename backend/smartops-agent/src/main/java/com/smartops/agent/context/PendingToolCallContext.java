package com.smartops.agent.context;

import com.smartops.agent.dto.VegetableAliasDTO;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 待确认工具调用上下文。
 *
 * 作用：
 * 当工具执行到一半发现参数有歧义，例如“青菜”对应多个候选项，
 * 系统不能继续查库存，而是要暂停。
 *
 * 暂停时，把这些信息保存起来：
 * 1. conversationId：属于哪一轮对话；
 * 2. toolName：原来准备调用哪个工具；
 * 3. arguments：原始工具参数；
 * 4. fieldName：哪个字段需要用户确认；
 * 5. candidates：候选项；
 * 6. createdTime：创建时间。
 *
 * 用户确认后，再取出这个上下文，恢复工具调用。
 */
@Data
public class PendingToolCallContext {

    /**
     * 对话 ID。
     */
    private String conversationId;

    /**
     * 工具名称。
     */
    private String toolName;

    /**
     * 原始工具参数。
     */
    private Map<String, Object> arguments = new HashMap<>();

    /**
     * 需要被替换的字段名。
     *
     * 示例：
     * vegetableName
     */
    private String fieldName;

    /**
     * 多候选列表
     */
    private List<VegetableAliasDTO> candidates = new ArrayList<>();

    /**
     * 创建时间。
     */
    private LocalDateTime createdTime;


}