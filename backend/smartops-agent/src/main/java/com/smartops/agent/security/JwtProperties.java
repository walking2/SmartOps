package com.smartops.agent.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** JWT 签发与验签配置，对应 application.yaml 中的 smartops.security.jwt。 */
@Data
@ConfigurationProperties(prefix = "smartops.security.jwt")
public class JwtProperties {
    /** Token 签发方标识，验签时会校验 issuer 是否一致 */
    private String issuer = "smartops-agent";
    /** HS256 对称签名密钥，长度至少 32 字节，必须通过配置提供 */
    private String secret;
    /** Access Token 有效期，默认 60 分钟 */
    private Duration accessTokenTtl = Duration.ofMinutes(60);
}
