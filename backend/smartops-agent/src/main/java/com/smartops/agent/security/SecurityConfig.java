package com.smartops.agent.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Spring Security 全局安全配置。
 *
 * 采用"登录接口签发 JWT + 其余接口按 OAuth2 资源服务器验签"的无状态模式：
 * 用户名密码认证由 {@link SystemUserDetailsService} 支撑，
 * 接口鉴权依赖 JWT 中的 roles / permissions claim 转换出的权限集合。
 * {@code @EnableMethodSecurity} 开启方法级注解鉴权（如 @PreAuthorize）。
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    /**
     * 密码编码器。
     *
     * @return Spring 官方推荐的委托编码器（默认 bcrypt，兼容 {id} 前缀的历史算法）
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * 登录认证管理器。
     *
     * 供登录接口调用，用数据库中的用户和密码哈希完成用户名密码校验。
     *
     * @param userDetailsService 从 RBAC 表加载用户的服务
     * @param passwordEncoder    密码编码器
     * @return 基于 DaoAuthenticationProvider 的认证管理器
     */
    @Bean
    AuthenticationManager authenticationManager(SystemUserDetailsService userDetailsService,
                                                PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /**
     * JWT 对称签名密钥。
     *
     * @param properties JWT 配置（读取 smartops.security.jwt.secret）
     * @return HMAC-SHA256 密钥
     */
    @Bean
    SecretKey jwtSecretKey(JwtProperties properties) {
        byte[] secret = properties.getSecret().getBytes(StandardCharsets.UTF_8);
        // HS256 安全要求：密钥长度不得低于 256 位（32 字节），过短直接启动失败
        if (secret.length < 32) {
            throw new IllegalStateException("smartops.security.jwt.secret must contain at least 32 bytes");
        }
        return new SecretKeySpec(secret, "HmacSHA256");
    }

    /**
     * JWT 编码器，登录成功后由 {@link JwtService} 用它签发 Token。
     *
     * @param key 对称签名密钥
     * @return 基于 Nimbus 的 JWT 编码器
     */
    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    /**
     * JWT 解码器，资源服务器用它对每次请求携带的 Token 验签。
     *
     * @param key        对称签名密钥（须与签发端一致）
     * @param properties JWT 配置
     * @return 带 issuer 与过期时间校验的解码器
     */
    @Bean
    JwtDecoder jwtDecoder(SecretKey key, JwtProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256)
                .build();
        // 默认校验器包含过期时间校验，再叠加 issuer 校验，防止其他系统签发的同密钥 Token 混入
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.getIssuer())));
        return decoder;
    }

    /**
     * HTTP 安全过滤链，定义每个接口的放行 / 鉴权规则。
     *
     * @param http         Spring Security 配置入口
     * @param jwtDecoder   JWT 解码器
     * @param errorHandler 认证 / 授权失败的统一 JSON 错误处理器
     * @return 安全过滤链
     * @throws Exception 构建过滤链失败时抛出
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder,
                                            SecurityErrorHandler errorHandler) throws Exception {
        return http
                // 纯 Token 认证的无状态 API，不依赖 Cookie 会话，CSRF 攻击面不存在，可安全关闭
                .csrf(csrf -> csrf.disable())
                // 不创建也不使用 HttpSession，每次请求都靠 JWT 自证身份
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 接口鉴权规则：只放行静态页面、登录、健康检查和错误页，其余一律要求已认证
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/", "/index.html", "/app.css", "/app.js", "/favicon.ico",
                                "/api/auth/login", "/health", "/error")
                        .permitAll()
                        .anyRequest().authenticated())
                // 未登录返回 401、权限不足返回 403，均由 SecurityErrorHandler 输出统一 JSON
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                // 以 OAuth2 资源服务器模式校验请求头中的 Bearer JWT，
                // 并把 Token 里的角色 / 权限 claim 转换成 Spring Security 权限
                .oauth2ResourceServer(resource -> resource
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler)
                        .jwt(jwt -> jwt.decoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    /**
     * 构建 JWT 到 Authentication 的转换器，替换默认的 scope 权限解析。
     */
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authoritiesConverter());
        return converter;
    }

    /**
     * 从 JWT claims 中提取权限集合。
     *
     * roles 加 "ROLE_" 前缀以支持 hasRole()，permissions 原样保留以支持 hasAuthority()。
     */
    private Converter<Jwt, Collection<GrantedAuthority>> authoritiesConverter() {
        return jwt -> {
            List<GrantedAuthority> authorities = new ArrayList<>();
            claimValues(jwt, "roles").forEach(role ->
                    authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
            claimValues(jwt, "permissions").forEach(permission ->
                    authorities.add(new SimpleGrantedAuthority(permission)));
            return authorities;
        };
    }

    /**
     * 安全读取 JWT 中的集合型 claim；claim 缺失或类型不符时返回空列表，避免解析异常。
     */
    private List<String> claimValues(Jwt jwt, String name) {
        Object value = jwt.getClaims().get(name);
        if (!(value instanceof Collection<?> collection)) return List.of();
        return collection.stream().map(Object::toString).toList();
    }
}
