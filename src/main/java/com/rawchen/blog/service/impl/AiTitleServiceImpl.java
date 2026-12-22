package com.rawchen.blog.service.impl;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.rawchen.blog.config.DeepseekConfig;
import com.rawchen.blog.service.AiTitleService;
import com.rawchen.blog.vo.TitleSuggestionVO;
import com.rawchen.blog.util.DeepseekThinkingUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AI 标题生成服务实现
 * <p>
 * 流程：文章标题/正文 -> DeepSeek 生成候选标题（短/长 + 标题党/平易近人/真实感）
 * <p>
 * 注意：请求默认关闭思考（思维链）模式，避免思维链抢占 max_tokens 导致正文为空；
 * 同时提示词保持简洁，并配套重试与思维链兜底解析（兼容未关闭思考的场景）。
 *
 * @author RawChen
 */
@Slf4j
@Service
public class AiTitleServiceImpl implements AiTitleService {

    /**
     * 风格：标题党（把爆点藏在标题里）
     */
    private static final String STYLE_CLICKBAIT = "clickbait";

    /**
     * 风格：平易近人
     */
    private static final String STYLE_PLAIN = "plain";

    /**
     * 风格：真实感
     */
    private static final String STYLE_REALISTIC = "realistic";

    /**
     * 长度：短标题
     */
    private static final String LENGTH_SHORT = "short";

    /**
     * 长度：长标题
     */
    private static final String LENGTH_LONG = "long";

    /**
     * 短标题最大字数
     */
    private static final int SHORT_MAX_LENGTH = 14;

    /**
     * 长标题最大字数
     */
    private static final int LONG_MAX_LENGTH = 32;

    /**
     * 短标题池上限字数（含轻微超长，用于补位）
     */
    private static final int SHORT_POOL_MAX_LENGTH = 16;

    /**
     * 长标题池上限字数（含轻微超长，超出部分会被截断）
     */
    private static final int LONG_POOL_MAX_LENGTH = 34;

    /**
     * 短标题理想字数
     */
    private static final int SHORT_TARGET_LENGTH = 13;

    /**
     * 长标题理想字数
     */
    private static final int LONG_TARGET_LENGTH = 26;

    /**
     * 每组最终选取的标题数量
     */
    private static final int TARGET_COUNT = 5;

    /**
     * 正文最大长度（避免token超限）
     */
    private static final int MAX_CONTENT_LENGTH = 3000;

    /**
     * 最大输出token（已关闭思考模式，正文额度独立）
     */
    private static final int MAX_TOKENS = 2000;

    /**
     * 请求超时时间（毫秒）
     */
    private static final int TIMEOUT = 120000;

    @Autowired
    private DeepseekConfig deepseekConfig;

    @Override
    public List<TitleSuggestionVO> generateTitles(String title, String content) {
        String brief = stripMarkdown(content);
        if (brief.length() > MAX_CONTENT_LENGTH) {
            brief = brief.substring(0, MAX_CONTENT_LENGTH);
        }

        // 首次请求：标准提示词
        DeepseekReply reply = callDeepseek(title, brief, buildSystemPrompt());
        List<TitleSuggestionVO> suggestions = parseSuggestions(reply.getContent());

        // 兜底1：正文为空时尝试从思维链里提取（模型可能已把结果写在思考过程中）
        if (suggestions.isEmpty() && StringUtils.hasText(reply.getReasoning())) {
            suggestions = parseSuggestions(reply.getReasoning());
            if (!suggestions.isEmpty()) {
                log.info("AI标题从思维链中解析到 {} 条候选标题", suggestions.size());
            }
        }

        // 兜底2：仍无结果时，用精简提示词重试一次（思维链更短，更容易输出正文）
        if (suggestions.isEmpty()) {
            log.warn("AI标题首次生成未解析到有效结果，使用精简提示词重试, finishReason={}", reply.getFinishReason());
            DeepseekReply retryReply = callDeepseek(title, brief, buildSimplePrompt());
            suggestions = parseSuggestions(retryReply.getContent());
            if (suggestions.isEmpty() && StringUtils.hasText(retryReply.getReasoning())) {
                suggestions = parseSuggestions(retryReply.getReasoning());
            }
        }

        if (suggestions.isEmpty()) {
            throw new RuntimeException("标题生成失败：未解析到有效标题，请稍后重试");
        }
        log.info("AI生成标题数量: {}", suggestions.size());
        return suggestions;
    }

    /**
     * 调用 DeepSeek 生成候选标题
     *
     * @return 模型回复（含正文与思维链）
     */
    private DeepseekReply callDeepseek(String title, String brief, String systemPrompt) {
        JSONObject body = new JSONObject();
        body.set("model", StringUtils.hasText(deepseekConfig.getChatModel())
                ? deepseekConfig.getChatModel() : "deepseek-chat");
        body.set("stream", false);
        body.set("temperature", 0.7);
        body.set("max_tokens", MAX_TOKENS);
        // 标题生成无需思维链，直接关闭（思维链会与正文抢占 max_tokens 额度）
        DeepseekThinkingUtils.applyThinking(body, deepseekConfig.isDisableThinking());

        JSONObject systemMsg = new JSONObject();
        systemMsg.set("role", "system");
        systemMsg.set("content", systemPrompt);

        JSONObject userMsg = new JSONObject();
        userMsg.set("role", "user");
        userMsg.set("content", "文章标题：" + (StringUtils.hasText(title) ? title.trim() : "无")
                + "\n\n文章正文：\n" + (StringUtils.hasText(brief) ? brief : "无"));

        body.set("messages", new JSONObject[]{systemMsg, userMsg});

        try (HttpResponse response = HttpRequest.post(deepseekConfig.getBaseUrl() + "/chat/completions")
                .header("Authorization", "Bearer " + deepseekConfig.getApiKey())
                .header("Content-Type", "application/json")
                .body(body.toString())
                .timeout(TIMEOUT)
                .execute()) {
            if (!response.isOk()) {
                log.error("AI生成标题失败: status={}, body={}", response.getStatus(), response.body());
                throw new RuntimeException("标题生成失败: " + response.getStatus());
            }

            JSONObject json = JSONUtil.parseObj(response.body());
            Object choices = json.get("choices");
            if (!(choices instanceof JSONArray) || ((JSONArray) choices).isEmpty()) {
                log.error("AI生成标题响应异常: {}", response.body());
                throw new RuntimeException("标题生成失败：响应格式错误");
            }

            JSONObject choice = ((JSONArray) choices).getJSONObject(0);
            JSONObject message = choice == null ? null : choice.getJSONObject("message");
            DeepseekReply reply = new DeepseekReply();
            reply.setContent(message == null ? null : message.getStr("content"));
            reply.setReasoning(message == null ? null : message.getStr("reasoning_content"));
            reply.setFinishReason(choice == null ? null : choice.getStr("finish_reason"));

            if (!StringUtils.hasText(reply.getContent())) {
                log.warn("AI生成标题响应正文为空: finish_reason={}, hasReasoning={}",
                        reply.getFinishReason(), StringUtils.hasText(reply.getReasoning()));
            }
            return reply;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            log.error("AI生成标题请求异常", e);
            throw new RuntimeException("标题生成失败: " + e.getMessage());
        }
    }

    /**
     * 构建提示词：10条标题 = 5条短 + 5条长，覆盖三种风格
     */
    private String buildSystemPrompt() {
        return "# 角色设定\n"
                + "你是一名资深中文自媒体编辑，擅长阅读文章正文并拟定吸引点击又不失真的标题。\n"
                + "\n"
                + "# 输出格式（严格遵守）\n"
                + "- 只输出一个 JSON 数组，不要输出任何解释、序号、前后缀或 Markdown 代码块\n"
                + "- 数组固定 16 个元素，每个元素结构如下："
                + "{\"title\": \"标题文本\", \"style\": \"风格\", \"lengthType\": \"长度类型\"}\n"
                + "- style 只能取 clickbait、plain、realistic 之一\n"
                + "- lengthType 只能取 short、long 之一\n"
                + "\n"
                + "# 数量与长度要求\n"
                + "- short（短标题）8 条：字符总数控制在 14 字以内，简洁有冲击力\n"
                + "- long（长标题）8 条：字符总数控制在 20 到 32 字之间，信息完整\n"
                + "- 三种风格都要出现：clickbait 4-6 条、plain 4-6 条、realistic 4-6 条\n"
                + "- 长度指字符总数（含数字与英文），写完后直接输出，不要逐条核算字数\n"
                + "\n"
                + "# 三种风格定义\n"
                + "- clickbait（标题党·藏锋）：把真正的爆点藏在标题里，用悬念、反差、冲突、情绪钩子让人想点开，"
                + "但不得夸大或编造，正文必须能接住标题的承诺\n"
                + "- plain（平易近人）：朴素直白、口语化，像和朋友聊天一样自然，不堆砌修辞\n"
                + "- realistic（真实感）：客观描述文章里的事实与细节，克制不夸张，不做承诺式表达\n"
                + "\n"
                + "# 硬性约束\n"
                + "- 必须严格基于文章实际内容，不得虚构事实、数据、人物或结论\n"
                + "- 10 条标题之间不得雷同\n"
                + "- 全部使用简体中文，不要英文、不要 emoji、不要引号包裹";
    }

    /**
     * 精简提示词：思维链更短，用于首次失败后的重试
     */
    private String buildSimplePrompt() {
        return "你是中文自媒体编辑。根据给定文章，输出 16 个候选标题的 JSON 数组，"
                + "不要任何解释。\n"
                + "格式：[{\"title\":\"标题\",\"style\":\"clickbait|plain|realistic\",\"lengthType\":\"short|long\"}]\n"
                + "其中 short 8 条（字符总数 14 字以内），long 8 条（字符总数 20-32 字），"
                + "三种风格混合出现，标题必须基于文章真实内容，全部简体中文。\n"
                + "直接输出 JSON 数组，不要核算字数。";
    }

    /**
     * 解析模型返回的候选标题，并按实际字数分桶选出 5 条短标题 + 5 条长标题
     */
    private List<TitleSuggestionVO> parseSuggestions(String rawText) {
        String jsonText = extractJsonArray(rawText);
        if (!StringUtils.hasText(jsonText)) {
            return new ArrayList<>();
        }

        List<TitleSuggestionVO> parsed = new ArrayList<>();
        try {
            JSONArray array = JSONUtil.parseArray(jsonText);
            Set<String> seen = new LinkedHashSet<>();
            for (Object item : array) {
                if (!(item instanceof JSONObject)) {
                    continue;
                }
                JSONObject obj = (JSONObject) item;
                String titleText = obj.getStr("title");
                if (!StringUtils.hasText(titleText)) {
                    continue;
                }
                titleText = titleText.trim();
                if (!seen.add(titleText)) {
                    continue;
                }
                TitleSuggestionVO vo = new TitleSuggestionVO();
                vo.setTitle(titleText);
                vo.setStyle(normalizeStyle(obj.getStr("style")));
                vo.setLengthType(normalizeLengthType(obj.getStr("lengthType"), titleText));
                parsed.add(vo);
            }
        } catch (Exception e) {
            log.error("解析AI标题结果异常", e);
            return new ArrayList<>();
        }
        return balanceSuggestions(parsed);
    }

    /**
     * 按实际字数分桶并均衡选出 5 条短标题 + 5 条长标题
     * <p>
     * 模型对 lengthType 的标注并不总是准确（可能把 20 字的标题标成短标题），
     * 因此以实际字数为准分桶；不足时从另一桶挑选最接近的完整标题补位，
     * 避免直接截断导致出现半截词。
     */
    private List<TitleSuggestionVO> balanceSuggestions(List<TitleSuggestionVO> parsed) {
        List<TitleSuggestionVO> shortPool = new ArrayList<>();
        List<TitleSuggestionVO> longPool = new ArrayList<>();
        for (TitleSuggestionVO vo : parsed) {
            int length = vo.getTitle().length();
            if (length <= SHORT_POOL_MAX_LENGTH) {
                shortPool.add(vo);
            } else if (length <= LONG_POOL_MAX_LENGTH) {
                longPool.add(vo);
            } else {
                // 明显超长：在标点处截断到长标题上限
                vo.setTitle(trimTo(vo.getTitle(), LONG_MAX_LENGTH));
                longPool.add(vo);
            }
        }

        List<TitleSuggestionVO> result = new ArrayList<>();

        // 短标题：优先取长度接近 14 字的
        List<TitleSuggestionVO> shorts = new ArrayList<>(shortPool);
        shorts.sort(Comparator.comparingInt(vo -> Math.abs(vo.getTitle().length() - SHORT_TARGET_LENGTH)));
        shorts = take(shorts, TARGET_COUNT);

        // 短标题不足时，从长标题池里取最短的（16~19 字）补位，保持语句完整
        if (shorts.size() < TARGET_COUNT) {
            List<TitleSuggestionVO> extra = new ArrayList<>(longPool);
            extra.sort(Comparator.comparingInt(vo -> vo.getTitle().length()));
            for (TitleSuggestionVO vo : extra) {
                if (shorts.size() >= TARGET_COUNT) {
                    break;
                }
                if (shorts.contains(vo) || result.contains(vo)) {
                    continue;
                }
                vo.setLengthType(LENGTH_SHORT);
                shorts.add(vo);
            }
        }
        for (TitleSuggestionVO vo : shorts) {
            vo.setLengthType(LENGTH_SHORT);
            result.add(vo);
        }

        // 长标题：优先取长度在 20~32 字之间的
        List<TitleSuggestionVO> longs = new ArrayList<>(longPool);
        longs.sort((a, b) -> {
            int scoreA = Math.abs(a.getTitle().length() - LONG_TARGET_LENGTH);
            int scoreB = Math.abs(b.getTitle().length() - LONG_TARGET_LENGTH);
            return Integer.compare(scoreA, scoreB);
        });
        longs = take(longs, TARGET_COUNT);

        // 长标题不足时，从短标题池里取最长的补位
        if (longs.size() < TARGET_COUNT) {
            List<TitleSuggestionVO> extra = new ArrayList<>(shortPool);
            extra.sort((a, b) -> Integer.compare(b.getTitle().length(), a.getTitle().length()));
            for (TitleSuggestionVO vo : extra) {
                if (longs.size() >= TARGET_COUNT) {
                    break;
                }
                if (longs.contains(vo) || result.contains(vo)) {
                    continue;
                }
                vo.setLengthType(LENGTH_LONG);
                longs.add(vo);
            }
        }
        for (TitleSuggestionVO vo : longs) {
            vo.setLengthType(LENGTH_LONG);
            result.add(vo);
        }
        return result;
    }

    /**
     * 取前 n 个元素
     */
    private List<TitleSuggestionVO> take(List<TitleSuggestionVO> source, int n) {
        List<TitleSuggestionVO> target = new ArrayList<>(n);
        for (TitleSuggestionVO vo : source) {
            if (target.size() >= n) {
                break;
            }
            target.add(vo);
        }
        return target;
    }

    /**
     * 截断标题：优先在标点处断句，避免出现半截词
     */
    private String trimTo(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        for (int i = max; i > max / 2; i--) {
            char c = text.charAt(i);
            if (c == '，' || c == '。' || c == '：' || c == '；' || c == '、' || c == ' ' || c == ','
                    || c == ':' || c == ';' || c == '-' || c == '—') {
                String cut = text.substring(0, i).trim();
                if (cut.length() >= max / 2) {
                    return cut;
                }
            }
        }
        return text.substring(0, max).trim();
    }

    /**
     * 从模型返回文本中截取 JSON 数组片段
     */
    private String extractJsonArray(String rawText) {
        if (!StringUtils.hasText(rawText)) {
            return null;
        }
        String text = rawText.trim();
        // 去掉 ```json ``` 包裹
        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            text = firstLineEnd > 0 ? text.substring(firstLineEnd + 1) : text.substring(3);
            int fenceIndex = text.lastIndexOf("```");
            if (fenceIndex > 0) {
                text = text.substring(0, fenceIndex);
            }
        }
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return null;
        }
        return text.substring(start, end + 1);
    }

    /**
     * 规范化风格取值
     */
    private String normalizeStyle(String style) {
        if (!StringUtils.hasText(style)) {
            return STYLE_PLAIN;
        }
        String value = style.trim().toLowerCase();
        if (value.contains(STYLE_CLICKBAIT) || value.contains("标题党")) {
            return STYLE_CLICKBAIT;
        }
        if (value.contains(STYLE_REALISTIC) || value.contains("真实")) {
            return STYLE_REALISTIC;
        }
        if (value.contains(STYLE_PLAIN) || value.contains("平易")) {
            return STYLE_PLAIN;
        }
        return STYLE_PLAIN;
    }

    /**
     * 规范化长度类型取值：模型标注与实际字数冲突时，以实际字数为准
     */
    private String normalizeLengthType(String lengthType, String titleText) {
        int length = titleText == null ? 0 : titleText.trim().length();
        boolean declaredLong = false;
        if (StringUtils.hasText(lengthType)) {
            String value = lengthType.trim().toLowerCase();
            declaredLong = value.contains(LENGTH_LONG) || value.contains("长");
        }
        // 标注与实际长度明显冲突时按实际长度纠正
        if (declaredLong && length < SHORT_MAX_LENGTH) {
            return LENGTH_SHORT;
        }
        if (!declaredLong && length > LONG_MAX_LENGTH) {
            return LENGTH_LONG;
        }
        return declaredLong ? LENGTH_LONG : LENGTH_SHORT;
    }

    /**
     * 去除Markdown语法，得到纯文本内容
     */
    private String stripMarkdown(String content) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        return content
                .replaceAll("!\\[[^\\]]*]\\([^)]*\\)", " ")
                .replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replaceAll("```[\\s\\S]*?```", " ")
                .replaceAll("`([^`]*)`", "$1")
                .replaceAll("^#{1,6}\\s*", "")
                .replaceAll("[>*_~#\\-]{1,}", " ")
                .replaceAll("\\s{2,}", " ")
                .trim();
    }

    /**
     * DeepSeek 回复（正文 + 思维链 + 结束原因）
     */
    @lombok.Data
    private static class DeepseekReply {
        /**
         * 模型输出正文
         */
        private String content;

        /**
         * 思维链内容
         */
        private String reasoning;

        /**
         * 结束原因
         */
        private String finishReason;
    }
}
