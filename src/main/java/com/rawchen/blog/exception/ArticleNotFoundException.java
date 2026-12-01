package com.rawchen.blog.exception;

import com.rawchen.blog.common.ResultCode;

/**
 * 文章不存在异常
 * <p>
 * 属于可预期的业务异常（文章被删除、无权访问等），日志不打印堆栈。
 * <p>
 * 日志级别按调用场景区分：
 * <ul>
 *     <li>前台查询（{@link #silent()}）：爬虫会不断猜测文章 ID，"文章不存在"是常态响应，降级为 DEBUG</li>
 *     <li>后台管理操作：说明确实存在异常数据或误操作，保持 WARN</li>
 * </ul>
 *
 * @author Rawchen
 */
public class ArticleNotFoundException extends BusinessException {

    private static final long serialVersionUID = 1L;

    /**
     * 是否以 DEBUG 级别记录日志
     */
    private final boolean debug;

    public ArticleNotFoundException() {
        super(ResultCode.ARTICLE_NOT_FOUND);
        this.debug = false;
    }

    public ArticleNotFoundException(String message) {
        super(ResultCode.ARTICLE_NOT_FOUND, message);
        this.debug = false;
    }

    private ArticleNotFoundException(String message, boolean debug) {
        super(ResultCode.ARTICLE_NOT_FOUND, message);
        this.debug = debug;
    }

    /**
     * 前台查询场景专用：日志降级为 DEBUG 记录
     * <p>
     * 爬虫会不断猜测文章 ID，"文章不存在"属于预期内的常态响应，
     * 用 WARN 记录会在生产日志里刷出大量无意义条目。
     * 请求本身仍会记录到访问日志表，排查时可按路径与状态码回溯
     */
    public static ArticleNotFoundException silent() {
        return new ArticleNotFoundException(ResultCode.ARTICLE_NOT_FOUND.getMessage(), true);
    }

    public boolean isDebug() {
        return debug;
    }
}
