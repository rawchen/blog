package com.rawchen.blog.vo;

import com.rawchen.blog.entity.RssItem;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * RSS条目VO
 *
 * @author RawChen
 */
@Data
public class RssItemVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 条目ID
     */
    private Long id;

    /**
     * 所属订阅源ID
     */
    private Long feedId;

    /**
     * 所属订阅源标题
     */
    private String feedTitle;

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
     * 摘要
     */
    private String summary;

    /**
     * 首图地址
     */
    private String img;

    /**
     * 发布时间
     */
    private LocalDateTime publishedTime;

    /**
     * 入库时间
     */
    private LocalDateTime createTime;

    /**
     * 实体转换
     */
    public static RssItemVO from(RssItem item) {
        if (item == null) {
            return null;
        }
        RssItemVO vo = new RssItemVO();
        BeanUtils.copyProperties(item, vo);
        return vo;
    }
}
