package com.smartops.agent.business.dto;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 第二阶段业务查询工具的统一返回结构。
 * 作为各业务查询工具（损耗分析/库存预警/应付款/中转站库存等）的响应体，
 * 泛型 T 为具体的明细项类型。
 */
@Data
public class BusinessQueryResult<T> {
    /** 本次查询的实际生效条件（如时间范围、菜品名称等），便于回显和追溯 */
    private Map<String, Object> queryCondition = new LinkedHashMap<>();
    /** 汇总统计信息（如总条数、合计金额/数量等） */
    private Map<String, Object> summary = new LinkedHashMap<>();
    /** 明细数据列表，元素类型由具体工具决定 */
    private List<T> items = List.of();
    /** 给大模型/用户的建议或提示信息 */
    private String suggestion;
}
