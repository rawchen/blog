package com.rawchen.blog.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * GPT Image 图像生成配置类
 *
 * @author RawChen
 */
@Data
@Component
@ConfigurationProperties(prefix = "gpt.image")
public class GptImageConfig {

    /**
     * API基础URL
     */
    private String apiUrl = "https://api.gemiui.com";

    /**
     * API Key
     */
    private String apiKey;

    /**
     * 图像生成模型
     */
    private String model = "gpt-image-2";

    /**
     * 生成图片尺寸（宽x高），封面图默认 1680x720
     */
    private String size = "1680x720";

    /**
     * 请求超时（毫秒），图像生成耗时较长
     */
    private Integer timeout = 600000;
}
