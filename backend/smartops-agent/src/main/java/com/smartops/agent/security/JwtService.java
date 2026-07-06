package com.smartops.agent.security;

import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

import java.time.Instant;

/** 登录成功后签发 SmartOps Access Token。 */
@Service
@RequiredArgsConstructor
public class JwtService {
    /** JWT 编码器，负责按 HS256 对 claims 签名 */
    private final JwtEncoder jwtEncoder;
    /** JWT 签发配置（issuer、密钥、有效期） */
    private final JwtProperties properties;

    /**
     * 将用户 ID 放入 subject，并将角色、权限写入受签名保护的 claims。
     * JWT 只保存认证快照，不保存密码等敏感凭据。
     *
     * @param principal 已通过用户名密码认证的登录用户快照
     * @return 签发的 Token 字符串及其过期时间
     */
    public IssuedToken issue(SystemUserPrincipal principal) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.getAccessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.getIssuer())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(principal.getUserId().toString())
                .claim("username", principal.getUsername())
                .claim("realName", principal.getRealName())
                .claim("department", principal.getDepartment())
                .claim("roles", principal.getRoles())
                .claim("permissions", principal.getPermissions())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, expiresAt);
    }

    /**
     * 签发结果。
     *
     * @param value     JWT 字符串
     * @param expiresAt Token 过期时间
     */
    public record IssuedToken(String value, Instant expiresAt) { }
}
