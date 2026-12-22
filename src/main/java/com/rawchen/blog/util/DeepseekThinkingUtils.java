package com.rawchen.blog.util;

import cn.hutool.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * DeepSeek 思考（思维链）模式控制工具
 * <p>
 * DeepSeek 模型默认开启思考模式，思维链会与正文共享 max_tokens 额度，
 * 额度不足时会出现 {@code finish_reason=length} 且正文为空的失败。
 * 标题生成、摘要、封面描述等「一次性直出」场景无需思维链，可直接关闭。
 * <p>
 * 参数说明（OpenAI 兼容格式）：
 * <ul>
 *     <li>{@code thinking: {"type": "disabled"}} —— 关闭思考模式</li>
 *     <li>{@code reasoning_effort: "none"} —— 关闭思考模式（另一种写法）</li>
 * </ul>
 * 两者同时下发可兼容不同网关实现。
 *
 * @author RawChen
 */
public final class DeepseekThinkingUtils {

    /**
     * 关闭思考模式
     */
    public static final String THINKING_DISABLED = "disabled";

    /**
     * 关闭思考强度的取值
     */
    public static final String EFFORT_NONE = "none";

    private DeepseekThinkingUtils() {
    }

    /**
     * 按需设置思考模式（Map 请求体）
     *
     * @param body            请求体
     * @param disableThinking true 表示关闭思考模式
     */
    public static void applyThinking(Map<String, Object> body, boolean disableThinking) {
        if (body == null || !disableThinking) {
            return;
        }
        Map<String, Object> thinking = new HashMap<>(2);
        thinking.put("type", THINKING_DISABLED);
        body.put("thinking", thinking);
        body.put("reasoning_effort", EFFORT_NONE);
    }

    /**
     * 按需设置思考模式（JSONObject 请求体）
     *
     * @param body            请求体
     * @param disableThinking true 表示关闭思考模式
     */
    public static void applyThinking(JSONObject body, boolean disableThinking) {
        if (body == null || !disableThinking) {
            return;
        }
        JSONObject thinking = new JSONObject();
        thinking.set("type", THINKING_DISABLED);
        body.set("thinking", thinking);
        body.set("reasoning_effort", EFFORT_NONE);
    }
}
