package com.rawchen.blog.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * DeepSeek AI配置类
 *
 * @author RawChen
 * @date 2025-05-09
 */
@Data
@Component
@ConfigurationProperties(prefix = "deepseek")
public class DeepseekConfig {

    /**
     * API Key
     */
    private String apiKey;

    /**
     * API基础URL
     */
    private String baseUrl = "https://api.deepseek.com";

    /**
     * 聊天模型
     */
    private String chatModel = "deepseek-v4-flash";

    /**
     * 是否关闭思考（思维链）模式
     * <p>
     * 模型默认开启思考模式，思维链与正文共享 max_tokens 额度，
     * 标题/摘要/封面描述等一次性直出场景关闭后更快、更稳定
     */
    private boolean disableThinking = true;
}
