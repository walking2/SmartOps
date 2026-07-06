package com.smartops.agent.service;

import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.dto.VegetableAliasDTO;
import com.smartops.agent.dto.VegetableNormalizeResultDTO;
import com.smartops.agent.mapper.VegetableAliasMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 菜品别名服务。
 *
 * 在链路中的位置：库存/经营类工具查询前的名称标准化入口，
 * 把用户口语化的菜品叫法映射为数据库中的标准菜品名，
 * 多义时给出候选项供澄清流程使用。
 */
@Service
public class VegetableAliasService {

    /** 菜品别名表 Mapper。 */
    private final VegetableAliasMapper vegetableAliasMapper;

    public VegetableAliasService(VegetableAliasMapper vegetableAliasMapper) {
        this.vegetableAliasMapper = vegetableAliasMapper;
    }

    /**
     * 菜品名称标准化
     *
     * 结果状态只有三种：MATCHED（唯一命中）、AMBIGUOUS（多个候选，需要用户确认）、
     * NOT_FOUND（无别名记录或输入为空）。
     *
     * @param aliasName 用户输入的菜品名称（别名或标准名）
     * @return 标准化结果，含状态、标准名或候选项列表
     */
    public VegetableNormalizeResultDTO normalizeVegetableName(String aliasName) {
        String cleanName = cleanInput(aliasName);

        VegetableNormalizeResultDTO result = new VegetableNormalizeResultDTO();
        result.setOriginalName(aliasName);

        if (!StringUtils.hasText(cleanName)) {
            result.setNormalizeStatus("NOT_FOUND");
            result.setMessage("菜品名称不能为空");
            return result;
        }

        List<VegetableAliasDTO> candidates = vegetableAliasMapper.queryActiveAliasByAliasName(cleanName);

        if (candidates == null || candidates.isEmpty()) {
            result.setNormalizeStatus("NOT_FOUND");
            result.setMessage("未找到菜品别名对应的标准名称：" + cleanName);
            return result;
        }

        if (candidates.size() == 1) {
            VegetableAliasDTO matched = candidates.get(0);

            result.setNormalizeStatus("MATCHED");
            result.setStandardName(matched.getStandardName());
            result.setMessage("已匹配到标准菜品：" + matched.getStandardName());
            return result;
        }

        result.setNormalizeStatus("AMBIGUOUS");
        result.setCandidates(candidates);
        result.setMessage("该菜品名称存在多个可能，请用户确认具体是哪一种：" + cleanName);
        return result;
    }

    /**
     * 基础清洗：去掉空格和用户误输入的引号
     */
    private String cleanInput(String input) {
        if (input == null) {
            return null;
        }

        return input
                .trim()
                .replace("\"", "")
                .replace("'", "")
                .replace("“", "")
                .replace("”", "");
    }
    /**
     * 标准化菜品名称并转换为库存查询结果的中间形态。
     *
     * 约定：message 为空表示唯一命中可直接继续查询；
     * needConfirm=true 表示多义，需要走澄清流程；
     * 其余情况 message 为不可继续的失败原因。
     *
     * @param vegetableName 用户输入的菜品名称
     * @return 携带标准名或候选项/失败信息的查询结果
     */
    public StockQueryResultDTO getStandardName(String vegetableName){
        VegetableNormalizeResultDTO normalizeResult = normalizeVegetableName(vegetableName);

        StockQueryResultDTO result = new StockQueryResultDTO();
        result.setOriginalName(vegetableName);
        result.setNormalizeStatus(normalizeResult.getNormalizeStatus());
        result.setCandidates(normalizeResult.getCandidates());

        if ("NOT_FOUND".equals(normalizeResult.getNormalizeStatus())) {
            result.setMessage(normalizeResult.getMessage());
            return result;
        }

        if ("AMBIGUOUS".equals(normalizeResult.getNormalizeStatus())) {
            result.setMessage("菜品名称存在多个候选，请用户确认后再查询库存");
            result.setNeedConfirm(true);
            return result;
        }
        result.setStandardName(normalizeResult.getStandardName());
        return result;
    }
}