package com.smartops.agent.service;

import com.smartops.agent.business.dto.*;
import com.smartops.agent.mapper.BusinessOperationMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * BusinessOperationQueryService 业务运营查询服务的单元测试：
 * 覆盖供应商应付汇总、中转站库存、损耗分析与库存预警四类查询的汇总计算与参数校验。
 */
@ExtendWith(MockitoExtension.class)
class BusinessOperationQueryServiceTest {
    @Mock private BusinessOperationMapper mapper;
    @Mock private BusinessVegetableResolver vegetableResolver;
    private BusinessOperationQueryService service;

    /** 使用 mock 的 Mapper 与菜名解析器、真实的日期范围解析器构造被测服务。 */
    @BeforeEach
    void setUp() {
        service = new BusinessOperationQueryService(
                mapper, new BusinessDateRangeResolver(), vegetableResolver);
    }

    /** 给定供应商应付明细，当查询应付汇总时，应统计未付金额与供应商数量并给出处理建议。 */
    @Test
    void supplierPayableBuildsFinancialSummary() {
        SupplierPayableItem item = new SupplierPayableItem();
        item.setSupplierName("绿源蔬菜供应商");
        item.setPayableAmount(new BigDecimal("900"));
        item.setPaidAmount(new BigDecimal("500"));
        item.setUnpaidAmount(new BigDecimal("400"));
        when(mapper.querySupplierPayable(isNull(), isNull(), isNull(), eq(20)))
                .thenReturn(List.of(item));

        BusinessQueryResult<SupplierPayableItem> result =
                service.querySupplierPayable(null, null, null, null);

        assertEquals(new BigDecimal("400"), result.getSummary().get("unpaidAmount"));
        assertEquals(1, result.getSummary().get("supplierCount"));
        assertTrue(result.getSuggestion().contains("优先处理"));
    }

    /** 给定用户使用菜名别名（西红柿），当查询中转站库存时，应先解析为标准名（番茄）再查库并汇总应收缺口。 */
    @Test
    void transferQueryUsesStandardVegetableName() {
        when(vegetableResolver.resolve(eq("西红柿"), eq("query_transfer_station_stock"), anyMap()))
                .thenReturn(new BusinessVegetableResolver.Resolution("番茄", null));
        TransferStationStockItem item = new TransferStationStockItem();
        item.setCurrentQuantity(new BigDecimal("42"));
        item.setReceivableAmount(new BigDecimal("480"));
        item.setUnreceivedAmount(new BigDecimal("180"));
        when(mapper.queryTransferStationStock(any(), any(), eq("番茄")))
                .thenReturn(List.of(item));

        Object raw = service.queryTransferStationStock("今天", null, "西红柿", Map.of());

        assertInstanceOf(BusinessQueryResult.class, raw);
        BusinessQueryResult<?> result = (BusinessQueryResult<?>) raw;
        assertEquals("番茄", result.getQueryCondition().get("vegetableName"));
        assertEquals(new BigDecimal("180"), result.getSummary().get("unreceivedAmount"));
    }

    /** 给定损耗明细数据，当分析最近 7 天损耗时，汇总应包含总损耗量与最大损耗率。 */
    @Test
    void damageQuerySummarizesTotalLoss() {
        when(vegetableResolver.resolve(isNull(), eq("analyze_damage_loss"), anyMap()))
                .thenReturn(new BusinessVegetableResolver.Resolution(null, null));
        DamageLossItem item = new DamageLossItem();
        item.setTotalLossQuantity(new BigDecimal("28"));
        item.setLossRate(new BigDecimal("6.50"));
        when(mapper.analyzeDamageLoss(any(), any(), isNull())).thenReturn(List.of(item));

        BusinessQueryResult<?> result = (BusinessQueryResult<?>)
                service.analyzeDamageLoss("最近7天", null, null, Map.of());

        assertEquals(new BigDecimal("28"), result.getSummary().get("totalLossQuantity"));
        assertEquals(new BigDecimal("6.50"), result.getSummary().get("maxLossRate"));
    }

    /** 给定不支持的预警类型 UNKNOWN，当查询库存预警时，应抛出参数异常（提示合法取值）且不触达数据库。 */
    @Test
    void stockWarningRejectsUnknownType() {
        when(vegetableResolver.resolve(isNull(), eq("query_stock_warning"), anyMap()))
                .thenReturn(new BusinessVegetableResolver.Resolution(null, null));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.queryStockWarning(null, "UNKNOWN", Map.of()));

        assertTrue(exception.getMessage().contains("LOW"));
        verifyNoInteractions(mapper);
    }
}
