package com.rawchen.blog.exception;

import com.rawchen.blog.common.R;
import com.rawchen.blog.common.ResultCode;
import com.rawchen.blog.entity.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import java.util.stream.Collectors;

/**
 * 全局异常处理器
 *
 * @author RawChen
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 文章不存在异常
     * <p>
     * 前台查询场景（爬虫猜测 ID 命中不存在的文章）降级为 DEBUG 记录，
     * 后台管理场景保持 WARN，两者都不打印异常堆栈
     */
    @ExceptionHandler(ArticleNotFoundException.class)
    public R<?> handleArticleNotFoundException(ArticleNotFoundException e) {
        if (e.isDebug()) {
            log.debug("业务异常: {}", e.getMessage());
        } else {
            log.warn("业务异常: {}", e.getMessage());
        }
        return R.fail(ResultCode.ARTICLE_NOT_FOUND.getCode(), e.getMessage());
    }

    /**
     * 业务异常
     * <p>
     * 4xx 客户端错误、1xxx 业务错误属于可预期异常，仅 WARN 记录，不打印堆栈；
     * 5xx 系统错误才使用 ERROR 记录完整堆栈
     */
    @ExceptionHandler(BusinessException.class)
    public R<?> handleBusinessException(BusinessException e) {
        if (isExpectedError(e.getCode())) {
            log.warn("业务异常: {}", e.getMessage());
        } else {
            log.error("业务异常: {}", e.getMessage(), e);
        }
        return R.fail(e.getCode(), e.getMessage());
    }

    /**
     * 判断是否为可预期的业务错误（客户端错误 / 业务错误码），此类错误无需打印异常堆栈
     */
    private boolean isExpectedError(Integer code) {
        if (code == null) {
            return false;
        }
        // 4xx 客户端错误
        if (code >= 400 && code < 500) {
            return true;
        }
        // 1xxx 业务错误（如用户、文章、标签等不存在）
        return code >= 1000 && code < 2000;
    }

    /**
     * Spring Security 认证异常 - 用户名或密码错误
     */
    @ExceptionHandler(BadCredentialsException.class)
    public R<?> handleBadCredentialsException(BadCredentialsException e) {
        log.warn("认证失败: {}", e.getMessage());
        return R.fail(ResultCode.USER_PASSWORD_ERROR.getCode(), "用户名或密码错误");
    }

    /**
     * Spring Security 其他认证异常
     */
    @ExceptionHandler(AuthenticationException.class)
    public R<?> handleAuthenticationException(AuthenticationException e) {
        log.warn("认证异常: {}", e.getMessage());
        return R.fail(ResultCode.UNAUTHORIZED.getCode(), "认证失败");
    }

    /**
     * Spring Security 权限不足异常
     */
    @ExceptionHandler(AccessDeniedException.class)
    public R<?> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("权限不足: {}", e.getMessage());

        // 检查是否是访客用户
        String message = "权限不足";
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof User) {
            User user = (User) authentication.getPrincipal();
            if ("VISITOR".equals(user.getRole().name())) {
                message = "访客用户，不允许操作";
            }
        }

        return R.fail(403, message);
    }

    /**
     * 参数校验异常 - @Valid
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R<?> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        log.error("参数校验失败: {}", message);
        return R.fail(ResultCode.PARAM_VALID_ERROR.getCode(), message);
    }

    /**
     * 参数绑定异常
     */
    @ExceptionHandler(BindException.class)
    public R<?> handleBindException(BindException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        log.error("参数绑定失败: {}", message);
        return R.fail(ResultCode.PARAM_VALID_ERROR.getCode(), message);
    }

    /**
     * 参数校验异常 - @Validated
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public R<?> handleConstraintViolationException(ConstraintViolationException e) {
        String message = e.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.joining(", "));
        log.error("约束校验失败: {}", message);
        return R.fail(ResultCode.PARAM_VALID_ERROR.getCode(), message);
    }

    /**
     * 参数类型不匹配异常
     * <p>
     * 多数由爬虫/扫描器传入非法路径参数引起（如 /api/article/detail/abc），
     * 属于可预期的客户端错误，仅 WARN 记录，不打印堆栈
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public R<?> handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e) {
        String message = String.format("参数 '%s' 类型错误", e.getName());
        log.warn("参数类型不匹配: {}", message);
        return R.fail(ResultCode.BAD_REQUEST.getCode(), message);
    }

    /**
     * 数字格式异常
     * <p>
     * 通常由爬虫猜测 URL 路径参数引起（如 categoryId="Thymeleaf"），
     * 属于可预期的客户端错误，仅 WARN 记录，不打印堆栈
     */
    @ExceptionHandler(NumberFormatException.class)
    public R<?> handleNumberFormatException(NumberFormatException e) {
        log.warn("参数格式非法: {}", e.getMessage());
        return R.fail(ResultCode.BAD_REQUEST.getCode(), "参数格式非法");
    }

    /**
     * 非法参数异常
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public R<?> handleIllegalArgumentException(IllegalArgumentException e) {
        log.error("非法参数异常: {}", e.getMessage(), e);
        return R.fail(ResultCode.BAD_REQUEST.getCode(), e.getMessage());
    }

    /**
     * 其他异常
     */
    @ExceptionHandler(Exception.class)
    public R handleException(Exception e) {
        log.error("系统异常: {}", e.getMessage(), e);
        return R.fail(ResultCode.INTERNAL_SERVER_ERROR.getCode(), ResultCode.INTERNAL_SERVER_ERROR.getMessage());
    }
}
