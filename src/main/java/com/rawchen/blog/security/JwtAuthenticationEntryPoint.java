package com.rawchen.blog.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rawchen.blog.common.R;
import com.rawchen.blog.common.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * JWT认证入口点 - 处理未认证请求
 *
 * @author RawChen
 */
@Slf4j
@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException, ServletException {
        String uri = request.getRequestURI();
        // Token 过期属于登录态到期，是预期内的正常情况，用 DEBUG 避免逐请求刷 WARN
        boolean tokenExpired = Boolean.TRUE.equals(
                request.getAttribute(JwtAuthenticationFilter.TOKEN_EXPIRED_ATTRIBUTE));

        // 只对API路径记录WARN级别，其他路径（如扫描器探测）用DEBUG减少日志噪音
        if (tokenExpired) {
            log.debug("认证失败: Token已过期 - 请求路径: {}", uri);
        } else if (uri.startsWith("/api/")) {
            log.warn("认证失败: {} - 请求路径: {}", authException.getMessage(), uri);
        } else {
            log.debug("认证失败: {} - 请求路径: {}", authException.getMessage(), uri);
        }

        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);

        // 业务码必须保持 401：前端响应拦截器依赖 code===401 来清除本地 Token 并跳转登录页。
        // 若改成 ResultCode.TOKEN_EXPIRED(1102)，前端将不再清除 Token，
        // 过期 Token 会被继续带上所有请求，形成无限重放。
        R<?> result = R.fail(ResultCode.UNAUTHORIZED.getCode(), "登录已过期，请重新登录");
        response.getWriter().write(new ObjectMapper().writeValueAsString(result));
    }
}
