package com.rawchen.blog.exception;

import com.rawchen.blog.common.ResultCode;

/**
 * 文章不存在异常
 * <p>
 * 属于可预期的业务异常（文章被删除、无权访问等），日志仅做 WARN 级别记录，不打印堆栈
 *
 * @author RawChen
 */
public class ArticleNotFoundException extends BusinessException {

    private static final long serialVersionUID = 1L;

    public ArticleNotFoundException() {
        super(ResultCode.ARTICLE_NOT_FOUND);
    }

    public ArticleNotFoundException(String message) {
        super(ResultCode.ARTICLE_NOT_FOUND, message);
    }
}
