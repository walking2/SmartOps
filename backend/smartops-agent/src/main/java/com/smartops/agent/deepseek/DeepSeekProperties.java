package com.smartops.agent.deepseek;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * DeepSeek 大模型接入配置，通过 smartops.llm.deepseek 前缀覆盖默认值。
 */
@Data
@Component
@ConfigurationProperties(prefix = "smartops.llm.deepseek")
public class DeepSeekProperties {

    /**
     * DeepSeek OpenAI 兼容接口地址。
     */
    private String baseUrl = "https://api.deepseek.com";

    /**
     * DeepSeek API Key。
     */
    private String apiKey;

    /**
     * 模型名称。
     */
    private String model = "deepseek-v4-pro";

    /**
     * 温度。
     * 越低越稳定，工具调用场景建议 0.1 ~ 0.3。
     */
    private BigDecimal temperature = new BigDecimal("0.2");
}