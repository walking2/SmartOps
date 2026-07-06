package com.smartops.agent.service;

import com.smartops.agent.business.dto.BusinessQueryResult;
import com.smartops.agent.business.dto.DamageLossItem;
import com.smartops.agent.business.dto.OperationStatusReport;
import com.smartops.agent.business.dto.StockWarningItem;
import com.smartops.agent.business.dto.SupplierPayableItem;
import com.smartops.agent.business.dto.TransferStationStockItem;
import com.smartops.agent.purchase.dto.PurchaseSummaryResult;
import com.smartops.agent.security.CurrentUserService;
import com.smartops.agent.security.PermissionCodes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * OperationStatusAnalysisService 运营综合分析编排服务的单元测试：
 * 覆盖全权限聚合、无权限子域降级跳过、单子域故障隔离与日期缺省行为。
 */
@ExtendWith(MockitoExtension.class)
class OperationStatusAnalysisServiceTest {
    @Mock private BusinessOperationQueryService businessOperationQueryService;
    @Mock private PurchaseSummaryService purchaseSummaryService;
    @Mock private CurrentUserService currentUserService;
    private OperationStatusAnalysisService service;

    /** 使用 mock 的业务/采购/用户服务与真实日期解析器构造被测服务。 */
    @BeforeEach
    void setUp() {
        service = new OperationStatusAnalysisService(
                businessOperationQueryService, purchaseSummaryService,
                new BusinessDateRangeResolver(), currentUserService);
    }

    /** 给定全部子域有权限，当生成运营报告时，五个子域均应有数据、要点非空、无跳过与失败。 */
    @Test
    void fullPermissionsProduceAllSections() {
        when(currentUserService.hasPermission(anyString())).thenReturn(true);
        stubStockWarning();
        stubDamageLoss();
        stubPurchase();
        stubSupplierPayable();
        stubTransfer();

        OperationStatusReport report = service.analyze(null, null);

        assertNotNull(report.getStockWarningSection());
        assertNotNull(report.getDamageLossSection());
        assertNotNull(report.getPurchaseSection());
        assertNotNull(report.getSupplierPayableSection());
        assertNotNull(report.getTransferSection());
        assertFalse(report.getHighlights().isEmpty());
        assertTrue(report.getSkippedSections().isEmpty());
        assertTrue(report.getFailedSections().isEmpty());
    }

    /** 给定缺少损耗查询权限，当生成报告时，损耗子域应被跳过且不触达损耗查询服务。 */
    @Test
    void missingPermissionSkipsSectionWithoutQuerying() {
        when(currentUserService.hasPermission(anyString())).thenReturn(true);
        when(currentUserService.hasPermission(PermissionCodes.TOOL_LOSS_QUERY)).thenReturn(false);
        stubStockWarning();
        stubPurchase();
        stubSupplierPayable();
        stubTransfer();

        OperationStatusReport report = service.analyze("最近7天", null);

        assertNull(report.getDamageLossSection());
        assertTrue(report.getSkippedSections().stream().anyMatch(s -> s.contains("损耗")));
        // 无权限子域必须完全不触达业务查询，避免绕过原子查询的权限控制
        verify(businessOperationQueryService, never())
                .analyzeDamageLoss(any(), any(), any(), anyMap());
    }

    /** 给定采购子域查询抛异常，当生成报告时，该子域记入失败说明、其余子域照常返回。 */
    @Test
    void failingSectionIsIsolated() {
        when(currentUserService.hasPermission(anyString())).thenReturn(true);
        stubStockWarning();
        stubDamageLoss();
        stubSupplierPayable();
        stubTransfer();
        when(purchaseSummaryService.querySummary(any(), any(), isNull(), isNull(), anyMap()))
                .thenThrow(new RuntimeException("db down"));

        OperationStatusReport report = service.analyze("最近7天", null);

        assertNull(report.getPurchaseSection());
        assertTrue(report.getFailedSections().stream().anyMatch(s -> s.contains("采购")));
        // 故障隔离：其他子域不受影响
        assertNotNull(report.getStockWarningSection());
        assertNotNull(report.getTransferSection());
    }

    /** 给定起止日期均为空，当生成报告时，应按“最近7天”缺省范围向下传递。 */
    @Test
    void emptyDatesDefaultToLastSevenDays() {
        when(currentUserService.hasPermission(anyString())).thenReturn(true);
        stubDamageLoss();

        service.analyze(null, null);

        ArgumentCaptor<String> startCaptor = ArgumentCaptor.forClass(String.class);
        verify(businessOperationQueryService)
                .analyzeDamageLoss(startCaptor.capture(), isNull(), isNull(), anyMap());
        assertEquals("最近7天", startCaptor.getValue());
    }

    // ---- 各子域 mock 桩 ----

    private void stubStockWarning() {
        BusinessQueryResult<StockWarningItem> result = new BusinessQueryResult<>();
        result.getSummary().put("warningCount", 1);
        StockWarningItem item = new StockWarningItem();
        item.setVegetableName("白菜");
        item.setWarningType("LOW");
        item.setSuggestedReplenishment(new BigDecimal("50"));
        result.setItems(List.of(item));
        when(businessOperationQueryService.queryStockWarning(isNull(), isNull(), anyMap()))
                .thenReturn(result);
    }

    private void stubDamageLoss() {
        BusinessQueryResult<DamageLossItem> result = new BusinessQueryResult<>();
        result.getSummary().put("totalLossQuantity", new BigDecimal("28"));
        DamageLossItem item = new DamageLossItem();
        item.setVegetableName("番茄");
        item.setTotalLossQuantity(new BigDecimal("28"));
        item.setLossRate(new BigDecimal("6.50"));
        result.setItems(List.of(item));
        when(businessOperationQueryService.analyzeDamageLoss(any(), isNull(), isNull(), anyMap()))
                .thenReturn(result);
    }

    private void stubPurchase() {
        PurchaseSummaryResult result = new PurchaseSummaryResult();
        result.setTotalRecordCount(12);
        result.setTotalQuantity(new BigDecimal("300"));
        result.setTotalAmount(new BigDecimal("8600"));
        when(purchaseSummaryService.querySummary(any(), any(), isNull(), isNull(), anyMap()))
                .thenReturn(result);
    }

    private void stubSupplierPayable() {
        BusinessQueryResult<SupplierPayableItem> result = new BusinessQueryResult<>();
        result.getSummary().put("unpaidAmount", new BigDecimal("400"));
        SupplierPayableItem item = new SupplierPayableItem();
        item.setSupplierName("绿源蔬菜供应商");
        item.setPayableAmount(new BigDecimal("900"));
        item.setUnpaidAmount(new BigDecimal("400"));
        result.setItems(List.of(item));
        when(businessOperationQueryService.querySupplierPayable(any(), any(), isNull(), eq(5)))
                .thenReturn(result);
    }

    private void stubTransfer() {
        BusinessQueryResult<TransferStationStockItem> result = new BusinessQueryResult<>();
        result.getSummary().put("unreceivedAmount", new BigDecimal("180"));
        TransferStationStockItem item = new TransferStationStockItem();
        item.setVegetableName("番茄");
        item.setCurrentQuantity(new BigDecimal("42"));
        item.setUnreceivedAmount(new BigDecimal("180"));
        result.setItems(List.of(item));
        when(businessOperationQueryService.queryTransferStationStock(any(), isNull(), isNull(), anyMap()))
                .thenReturn(result);
    }
}
