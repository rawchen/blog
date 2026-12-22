package com.rawchen.blog.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * RSS订阅源条目统计
 *
 * @author RawChen
 */
@Data
public class RssFeedCountVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 订阅源ID
     */
    private Long feedId;

    /**
     * 条目数量
     */
    private Long cnt;
}
