package com.rawchen.blog.vo;

import com.rawchen.blog.entity.RssFeed;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * RSS订阅源VO
 *
 * @author RawChen
 */
@Data
public class RssFeedVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 订阅源ID
     */
    private Long id;

    /**
     * 标题
     */
    private String title;

    /**
     * 订阅地址
     */
    private String url;

    /**
     * 站点首页
     */
    private String siteUrl;

    /**
     * 站点图标
     */
    private String icon;

    /**
     * 描述
     */
    private String description;

    /**
     * 分组
     */
    private String category;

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

    /**
     * 已入库条目数
     */
    private Long itemCount;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 实体转换
     */
    public static RssFeedVO from(RssFeed feed) {
        if (feed == null) {
            return null;
        }
        RssFeedVO vo = new RssFeedVO();
        BeanUtils.copyProperties(feed, vo);
        return vo;
    }
}
