package com.rawchen.blog.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 音乐播放链接VO
 *
 * @author RawChen
 */
@Data
public class MusicUrlVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 播放链接
     */
    private String url;

    /**
     * 文件大小 (字节)
     */
    private Long size;

    /**
     * 码率 (kbps)
     */
    private Integer br;

    /**
     * 提示信息（无播放地址时说明原因，例如 VIP 付费曲目）
     */
    private String message;

    /**
     * 是否为 VIP / 付费曲目
     */
    private Boolean vip;

    /**
     * 最终生效的音源平台（跨平台回退时可能与请求平台不同）
     */
    private String source;

    /**
     * 最终生效的歌曲 ID（跨平台回退时可能与请求 ID 不同）
     */
    private String songId;
}