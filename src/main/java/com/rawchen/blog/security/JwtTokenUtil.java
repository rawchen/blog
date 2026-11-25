package com.rawchen.blog.security;

import com.rawchen.blog.config.JwtConfig;
import com.rawchen.blog.entity.User;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * JWT工具类
 *
 * @author RawChen
 */
@Slf4j
@Component
public class JwtTokenUtil {

    @Autowired
    private JwtConfig jwtConfig;

    private SecretKey secretKey;
    private JwtParser jwtParser;

    @PostConstruct
    public void init() {
        this.secretKey = Keys.hmacShaKeyFor(jwtConfig.getSecret().getBytes(StandardCharsets.UTF_8));
        this.jwtParser = Jwts.parser()
                .verifyWith(secretKey)
                .build();
    }

    /**
     * 生成Token
     */
    public String generateToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", user.getId());
        claims.put("role", user.getRole().name());
        return createToken(claims, user.getUsername());
    }

    /**
     * 生成Token（指定用户名和角色）
     */
    public String generateToken(String username, Long userId, String role) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        claims.put("role", role);
        return createToken(claims, username);
    }

    /**
     * 生成Token
     */
    private String createToken(Map<String, Object> claims, String subject) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + jwtConfig.getExpiration());

        return Jwts.builder()
                .claims(claims)
                .subject(subject)
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(secretKey)
                .compact();
    }

    /**
     * 从Token中获取用户名
     */
    public String getUsernameFromToken(String token) {
        try {
            Claims claims = getAllClaimsFromToken(token);
            return claims.getSubject();
        } catch (Exception e) {
            log.warn("从Token获取用户名失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 从Token中获取用户ID
     */
    public Long getUserIdFromToken(String token) {
        try {
            Claims claims = getAllClaimsFromToken(token);
            return claims.get("userId", Long.class);
        } catch (Exception e) {
            log.warn("从Token获取用户ID失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 从Token中获取角色
     */
    public String getRoleFromToken(String token) {
        try {
            Claims claims = getAllClaimsFromToken(token);
            return claims.get("role", String.class);
        } catch (Exception e) {
            log.warn("从Token获取角色失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 获取Token过期时间
     */
    public Date getExpirationDateFromToken(String token) {
        try {
            Claims claims = getAllClaimsFromToken(token);
            return claims.getExpiration();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 获取所有Claims
     */
    private Claims getAllClaimsFromToken(String token) {
        return jwtParser.parseSignedClaims(token).getPayload();
    }

    /**
     * Token 校验结果
     */
    public enum TokenState {
        /**
         * 有效
         */
        VALID,
        /**
         * 已过期——登录态到期，属正常业务状态，不是错误
         */
        EXPIRED,
        /**
         * 非法——签名不匹配、格式错误等
         */
        INVALID
    }

    /**
     * 解析并判断 Token 状态
     *
     * <p>Token 过期是预期内的正常业务状态（登录态到期），并不是异常。
     * 之前把它和真正的解析异常混在一起统一按 ERROR 记录，
     * 而前端 axios 请求拦截器会给「所有」请求（包括 40+ 个 permitAll 的公开接口）
     * 都带上 Authorization 头，公开接口又会正常返回 200、前端因此不会清除本地 Token，
     * 于是过期 Token 被无限重放，每个请求都产生一条 ERROR 日志。
     * 这里按异常性质分层记录，过期只按 DEBUG 输出。</p>
     */
    public TokenState parseTokenState(String token) {
        try {
            jwtParser.parseSignedClaims(token);
            return TokenState.VALID;
        } catch (ExpiredJwtException e) {
            // 登录态到期：预期内的正常情况，不记 ERROR
            log.debug("Token已过期: {}", e.getMessage());
            return TokenState.EXPIRED;
        } catch (SignatureException e) {
            // 密钥不匹配或 Token 被篡改
            log.warn("Token签名校验失败（密钥不匹配或Token被篡改）");
            return TokenState.INVALID;
        } catch (MalformedJwtException | UnsupportedJwtException | IllegalArgumentException e) {
            log.warn("Token格式非法: {}", e.getMessage());
            return TokenState.INVALID;
        } catch (Exception e) {
            log.error("Token验证失败: {}", e.getMessage(), e);
            return TokenState.INVALID;
        }
    }

    /**
     * 判断Token是否过期
     */
    public boolean isTokenExpired(String token) {
        return parseTokenState(token) == TokenState.EXPIRED;
    }

    /**
     * 验证Token是否有效
     */
    public boolean validateToken(String token) {
        return parseTokenState(token) == TokenState.VALID;
    }

    /**
     * 获取Token过期时间（秒）
     */
    public Long getExpirationSeconds() {
        return jwtConfig.getExpiration() / 1000;
    }
}