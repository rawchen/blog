package com.rawchen.blog.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import java.io.Serializable;

/**
 * RSS订阅源DTO
 *
 * @author RawChen
 */
@Data
public class RssFeedDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 订阅源ID（新增时为空）
     */
    private Long id;

    /**
     * 订阅地址
     */
    @NotBlank(message = "订阅地址不能为空")
    @Size(max = 1024, message = "订阅地址长度不能超过1024")
    private String url;

    /**
     * 订阅源标题（为空时自动探测）
     */
    @Size(max = 255, message = "标题长度不能超过255")
    private String title;

    /**
     * 站点首页
     */
    @Size(max = 1024, message = "站点首页长度不能超过1024")
    private String siteUrl;

    /**
     * 站点图标
     */
    @Size(max = 1024, message = "图标地址长度不能超过1024")
    private String icon;

    /**
     * 描述
     */
    @Size(max = 1024, message = "描述长度不能超过1024")
    private String description;

    /**
     * 分组
     */
    @Size(max = 64, message = "分组长度不能超过64")
    private String category;

    /**
     * 状态 1启用 0停用
     */
    private Integer status;

    /**
     * 刷新间隔(分钟)
     */
    private Integer fetchInterval;
}
