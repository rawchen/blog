package com.rawchen.blog.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * RSS订阅源实体
 *
 * @author RawChen
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("blog_rss_feed")
public class RssFeed extends BaseEntity {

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
     * md5(url) 唯一标识，用于去重
     */
    private String urlHash;

    /**
     * 站点首页
     */
    private String siteUrl;

    /**
     * 站点图标(绝对URL)
     */
    private String icon;

    /**
     * 订阅源描述
     */
    private String description;

    /**
     * 分组
     */
    private String category;

    /**
     * 条件请求 ETag
     */
    private String etag;

    /**
     * 条件请求 Last-Modified
     */
    private String lastModified;

    /**
     * 状态 1启用 0停用
     */
    private Integer status;

    /**
     * 刷新间隔(分钟)
     */
    private Integer fetchInterval;

    /**
     * 最后抓取时间
     */
    private LocalDateTime lastFetchTime;

    /**
     * 最后抓取结果 1成功 0失败
     */
    private Integer lastFetchStatus;

    /**
     * 最后抓取信息
     */
    private String lastFetchMessage;

    /**
     * 连续失败次数
     */
    private Integer errorCount;
}
