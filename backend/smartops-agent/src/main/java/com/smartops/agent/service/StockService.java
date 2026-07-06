package com.smartops.agent.service;

import com.smartops.agent.context.PendingToolCallContext;
import com.smartops.agent.dto.CurrentStockDTO;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.mapper.StockMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 库存查询服务。
 *
 * 在链路中的位置：库存类 Agent 工具的底层实现，
 * 负责菜品名称标准化 → 库存查询，标准化多义时触发澄清流程。
 */
@Service
public class StockService {

    /** 库存表 Mapper。 */
    private final StockMapper stockMapper;
    /** 菜品别名服务：用户输入名称 → 标准菜品名。 */
    private final VegetableAliasService vegetableAliasService;
    /** 澄清上下文服务：名称多义时保存待确认的工具调用。 */
    private final AgentClarificationService agentClarificationService;
    public StockService(StockMapper stockMapper, VegetableAliasService vegetableAliasService,AgentClarificationService agentClarificationService) {
        this.stockMapper = stockMapper;
        this.vegetableAliasService = vegetableAliasService;
        this.agentClarificationService=agentClarificationService;
    }

    /**
     * 查询全部菜品的当前库存。
     *
     * @return 当前库存列表
     */
    public List<CurrentStockDTO> queryCurrentStock() {
        return stockMapper.queryCurrentStock();
    }

    /**
     * 按菜品名称精确查询当前库存（不做名称标准化）。
     *
     * @param vegetableName 标准菜品名称
     * @return 库存记录，不存在时返回 null
     */
    public CurrentStockDTO queryCurrentStockByVegetableName(String vegetableName) {
        return stockMapper.queryCurrentStockByVegetableName(vegetableName);
    }

    /**
     * 根据用户输入的菜品名称查询库存：
     * 先做菜品标准化，再查询库存。
     *
     * @param vegetableName 用户输入的菜品名称（可能是别名或模糊叫法）
     * @param toolName      发起本次查询的工具名（用于澄清后恢复原工具调用）
     * @param params        原始工具参数（含 _conversationId 内部参数）
     * @return 查询结果：命中库存、或多义候选项（needConfirm=true）、或匹配失败提示
     */
    public StockQueryResultDTO queryCurrentStockWithNormalize(String vegetableName, String toolName, Map<String, Object> params) {

        StockQueryResultDTO result = vegetableAliasService.getStandardName(vegetableName);
        // message 有值说明标准化未直接命中（多义或未匹配），无法继续查库存
        if(StringUtils.hasText(result.getMessage())){
            if(result.isNeedConfirm()){
                // 多义分支：保存待确认上下文，等用户从候选项中选定后重放本工具
                PendingToolCallContext pendingToolCallContext=new PendingToolCallContext();
                pendingToolCallContext.setArguments(params == null ? Map.of() : Map.copyOf(params));
                pendingToolCallContext.setToolName(toolName);
                pendingToolCallContext.setFieldName("vegetableName");
                pendingToolCallContext.setCandidates(result.getCandidates());
                // 优先沿用调用方传入的会话 ID，缺省时生成新会话
                Object requestedId = params == null ? null : params.get("_conversationId");
                String conversationId = requestedId == null || requestedId.toString().isBlank()
                        ? UUID.randomUUID().toString() : requestedId.toString();
                pendingToolCallContext.setConversationId(conversationId);
                pendingToolCallContext.setCreatedTime(java.time.LocalDateTime.now());
                agentClarificationService.savePendingContext(pendingToolCallContext);
                result.setConversationId(conversationId);
            }
            return  result;
        }

        // 标准化唯一命中：用标准名查询库存
        String standardName = result.getStandardName();
        result.setStandardName(standardName);

        CurrentStockDTO stock = stockMapper.queryCurrentStockByVegetableName(standardName);
        result.setStock(stock);

        if (stock == null) {
            result.setMessage("已匹配到标准菜品：" + standardName + "，但当前暂无库存记录");
        } else {
            result.setMessage("已根据标准菜品名称查询库存");
        }

        return result;
    }

}
