package com.smartops.agent.controller;

import com.smartops.agent.common.ApiResponse;
import com.smartops.agent.dto.VegetableNormalizeResultDTO;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.VegetableAliasService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * 菜品别名接口。
 *
 * 将用户口语化的菜品叫法（别名）标准化为系统内的规范菜品名称，
 * 供库存查询等业务在名称匹配前统一口径。
 */
@RestController
@RequestMapping("/api/vegetable")
public class VegetableAliasController {

    /** 菜品别名服务，负责别名到标准名称的映射。 */
    private final VegetableAliasService vegetableAliasService;

    public VegetableAliasController(VegetableAliasService vegetableAliasService) {
        this.vegetableAliasService = vegetableAliasService;
    }

    /**
     * 菜品名称标准化
     *
     * 权限要求：需要库存查询权限（@PreAuthorize HAS_STOCK_QUERY）。
     *
     * @param aliasName 用户输入的菜品别名（如口语叫法、简称）
     * @return 标准化结果（标准名称及匹配信息）
     */
    @GetMapping("/normalize")
    @PreAuthorize(PermissionCodes.HAS_STOCK_QUERY)
    public ApiResponse<VegetableNormalizeResultDTO> normalizeVegetableName(
            @RequestParam String aliasName
    ) {
        VegetableNormalizeResultDTO result = vegetableAliasService.normalizeVegetableName(aliasName);
        return ApiResponse.success(result);
    }
}