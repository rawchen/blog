package com.rawchen.blog.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * RSS条目实体
 *
 * @author RawChen
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("blog_rss_item")
public class RssItem extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 所属订阅源ID
     */
    private Long feedId;

    /**
     * 源内唯一标识
     */
    private String guid;

    /**
     * md5(feedId|guid) 唯一标识，用于去重
     */
    private String guidHash;

    /**
     * 标题
     */
    private String title;

    /**
     * 原文链接
     */
    private String link;

    /**
     * 作者
     */
    private String author;

    /**
     * 站点名称
     */
    private String siteName;

    /**
     * 纯文本摘要
     */
    private String summary;

    /**
     * 首图地址
     */
    private String img;

    /**
     * HTML正文
     */
    private String content;

    /**
     * 发布时间
     */
    private LocalDateTime publishedTime;
}
