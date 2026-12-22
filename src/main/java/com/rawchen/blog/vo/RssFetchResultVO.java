package com.rawchen.blog.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * RSS抓取结果
 *
 * @author RawChen
 */
@Data
public class RssFetchResultVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 参与抓取的订阅源数量
     */
    private Integer feedCount = 0;

    /**
     * 抓取成功数量
     */
    private Integer successCount = 0;

    /**
     * 抓取失败数量
     */
    private Integer failCount = 0;

    /**
     * 内容未变化跳过数量(304)
     */
    private Integer skipCount = 0;

    /**
     * 新增条目数量
     */
    private Integer newItemCount = 0;

    /**
     * 库内条目总数
     */
    private Integer totalItemCount = 0;

    /**
     * 朋友圈同步条目数量
     */
    private Integer momentCount = 0;

    /**
     * 耗时(毫秒)
     */
    private Long cost = 0L;

    /**
     * 失败明细
     */
    private List<FeedError> errors = new ArrayList<>();

    /**
     * 结果描述
     */
    private String message;

    /**
     * 订阅源抓取失败明细
     */
    @Data
    public static class FeedError implements Serializable {

        private static final long serialVersionUID = 1L;

        /**
         * 订阅源标题
         */
        private String title;

        /**
         * 订阅地址
         */
        private String url;

        /**
         * 失败原因
         */
        private String message;

        public FeedError() {
        }

        public FeedError(String title, String url, String message) {
            this.title = title;
            this.url = url;
            this.message = message;
        }
    }
}
