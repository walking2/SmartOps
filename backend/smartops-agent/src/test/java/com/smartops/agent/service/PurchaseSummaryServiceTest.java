package com.smartops.agent.service;

import com.smartops.agent.context.PendingToolCallContext;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.dto.VegetableAliasDTO;
import com.smartops.agent.mapper.PurchaseSummaryMapper;
import com.smartops.agent.purchase.dto.PurchaseSummaryResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * PurchaseSummaryService 采购汇总查询服务的单元测试：验证菜名别名标准化查询与歧义菜名触发澄清挂起的两条路径。
 */
@ExtendWith(MockitoExtension.class)
class PurchaseSummaryServiceTest {
    @Mock private PurchaseSummaryMapper purchaseSummaryMapper;
    @Mock private VegetableAliasService vegetableAliasService;
    private AgentClarificationService clarificationService;
    private PurchaseSummaryService service;

    /** 使用 mock 的 Mapper/别名服务与真实的澄清服务构造被测服务。 */
    @BeforeEach
    void setUp() {
        // 使用真实内存服务，验证歧义出现时上下文确实被保存。
        clarificationService = new AgentClarificationService();
        service = new PurchaseSummaryService(purchaseSummaryMapper, vegetableAliasService, clarificationService);
    }

    /** 给定别名可唯一解析为标准菜名，当查询采购汇总时，应使用标准名（番茄）查库并回填到结果中。 */
    @Test
    void matchedAliasQueriesDatabaseWithStandardName() {
        StockQueryResultDTO normalized = new StockQueryResultDTO();
        normalized.setStandardName("番茄");
        when(vegetableAliasService.getStandardName("西红柿")).thenReturn(normalized);
        when(purchaseSummaryMapper.queryPurchaseSummary(any(), any(), eq("番茄"))).thenReturn(List.of());

        Object result = service.querySummary("今天", null, "西红柿", "conversation-1",
                Map.of("startDate", "今天", "vegetableName", "西红柿"));

        assertInstanceOf(PurchaseSummaryResult.class, result);
        assertEquals("番茄", ((PurchaseSummaryResult) result).getVegetableName());
        verify(purchaseSummaryMapper).queryPurchaseSummary(any(), any(), eq("番茄"));
    }

    /** 给定菜名存在多个候选（歧义），当查询采购汇总时，应返回待确认结果、挂起原工具调用上下文且不查库。 */
    @Test
    void ambiguousAliasPausesOriginalToolCall() {
        VegetableAliasDTO candidate = new VegetableAliasDTO();
        candidate.setAliasName("青菜");
        candidate.setStandardName("上海青");
        StockQueryResultDTO normalized = new StockQueryResultDTO();
        normalized.setNeedConfirm(true);
        normalized.setCandidates(List.of(candidate));
        normalized.setMessage("请选择具体菜品");
        when(vegetableAliasService.getStandardName("青菜")).thenReturn(normalized);

        Object result = service.querySummary("今天", null, "青菜", "conversation-2",
                Map.of("startDate", "今天", "vegetableName", "青菜"));

        assertSame(normalized, result);
        assertEquals("conversation-2", normalized.getConversationId());
        PendingToolCallContext pending = clarificationService.getPendingContext("conversation-2");
        assertNotNull(pending);
        assertEquals("query_purchase_summary", pending.getToolName());
        assertEquals("今天", pending.getArguments().get("startDate"));
        verifyNoInteractions(purchaseSummaryMapper);
    }
}
