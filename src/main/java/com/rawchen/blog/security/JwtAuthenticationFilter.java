package com.rawchen.blog.security;

import com.rawchen.blog.config.JwtConfig;
import com.rawchen.blog.entity.User;
import com.rawchen.blog.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;

/**
 * JWT认证过滤器
 *
 * @author RawChen
 */
@Slf4j
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JwtTokenUtil jwtTokenUtil;

    @Autowired
    private JwtConfig jwtConfig;

    @Autowired
    private UserMapper userMapper;

    /**
     * 请求属性：标记本次请求携带的 Token 已过期。
     * 供 {@link JwtAuthenticationEntryPoint} 区分「登录态到期」与「真正的未授权」，
     * 避免把正常的登录态到期按 WARN 逐条记录。
     */
    public static final String TOKEN_EXPIRED_ATTRIBUTE = "com.rawchen.blog.jwt.tokenExpired";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // 获取Token
        String token = getTokenFromRequest(request);
        log.debug("JWT过滤器执行 - 请求URI: {}, Token存在: {}", request.getRequestURI(), StringUtils.hasText(token));

        if (StringUtils.hasText(token)) {
            JwtTokenUtil.TokenState tokenState = jwtTokenUtil.parseTokenState(token);
            if (tokenState == JwtTokenUtil.TokenState.VALID) {
                try {
                    // 从Token中获取用户名
                    String username = jwtTokenUtil.getUsernameFromToken(token);
                    log.debug("从Token获取用户名: {}", username);

                    if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                        // 查询用户信息
                        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                                .eq(User::getUsername, username));

                        log.debug("查询用户结果: user={}, status={}", user != null ? user.getUsername() : "null", user != null ? user.getStatus() : "null");

                        if (user != null && user.getStatus() == 1) {
                            // 构建权限（角色）
                            SimpleGrantedAuthority authority = new SimpleGrantedAuthority("ROLE_" + user.getRole().name());

                            // 创建认证对象
                            UsernamePasswordAuthenticationToken authentication =
                                    new UsernamePasswordAuthenticationToken(user, null, Collections.singletonList(authority));
                            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                            // 设置到Security上下文
                            SecurityContextHolder.getContext().setAuthentication(authentication);
                            log.debug("设置用户认证信息成功: {}, userId={}", username, user.getId());
                        } else {
                            log.warn("用户不存在或已被禁用: username={}, userStatus={}", username, user != null ? user.getStatus() : "用户不存在");
                        }
                    }
                } catch (Exception e) {
                    log.error("JWT认证失败: {}", e.getMessage(), e);
                }
            } else if (tokenState == JwtTokenUtil.TokenState.EXPIRED) {
                // 登录态到期是正常业务状态，按未认证处理即可。
                // 这里只记 DEBUG：前端 axios 请求拦截器会给「所有」请求都带上过期的
                // Authorization 头，按 WARN/ERROR 记录会瞬间把生产日志刷爆。
                request.setAttribute(TOKEN_EXPIRED_ATTRIBUTE, Boolean.TRUE);
                // 给前端一个明确信号，使其能清除本地已过期的 Token
                response.setHeader("X-Token-Expired", "true");
                log.debug("Token已过期，按未认证处理: URI={}", request.getRequestURI());
            } else {
                // 签名不匹配 / 格式非法：属于异常请求，需要关注。
                // 注意不要把 Token 明文写进日志（会造成凭据泄漏）
                log.warn("Token校验未通过，按未认证处理: URI={}", request.getRequestURI());
            }
        }

        filterChain.doFilter(request, response);
    }

    /**
     * 从请求中获取Token
     */
    private String getTokenFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader(jwtConfig.getHeader());
        log.debug("请求头 {} = {}", jwtConfig.getHeader(), bearerToken != null ? "Bearer ***" : "null");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith(jwtConfig.getTokenPrefix())) {
            return bearerToken.substring(jwtConfig.getTokenPrefix().length()).trim();
        }
        return null;
    }
}