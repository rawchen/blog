package com.rawchen.blog.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * RSS统计VO
 *
 * @author RawChen
 */
@Data
public class RssStatVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 订阅源总数
     */
    private Long feedCount = 0L;

    /**
     * 启用中的订阅源数
     */
    private Long enabledFeedCount = 0L;

    /**
     * 上次抓取失败的订阅源数
     */
    private Long failFeedCount = 0L;

    /**
     * 条目总数
     */
    private Long itemCount = 0L;

    /**
     * 今日新增条目数
     */
    private Long todayItemCount = 0L;

    /**
     * 朋友圈条目数
     */
    private Long momentCount = 0L;

    /**
     * 分组数量
     */
    private Long categoryCount = 0L;
}
