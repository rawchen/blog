package com.rawchen.blog.service.impl;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.rawchen.blog.config.DeepseekConfig;
import com.rawchen.blog.config.GptImageConfig;
import com.rawchen.blog.config.OssConfig;
import com.rawchen.blog.service.AiImageService;
import com.rawchen.blog.service.ConfigService;
import com.rawchen.blog.service.OssUploadService;
import com.rawchen.blog.util.DeepseekThinkingUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.UUID;

/**
 * AI 图片生成服务实现
 * <p>
 * 流程：正文 -> 画面描述（可选：DeepSeek 提炼）-> GPT Image 生成 -> 上传OSS -> 拼接封面样式
 *
 * @author RawChen
 */
@Slf4j
@Service
public class AiImageServiceImpl implements AiImageService {

    /**
     * 站点配置键：OSS封面图片处理样式
     */
    private static final String KEY_OSS_STYLE_COVER = "oss_style_cover";

    /**
     * 默认封面样式
     */
    private static final String DEFAULT_COVER_STYLE = "?x-oss-process=style/cover";

    @Autowired
    private GptImageConfig gptImageConfig;

    @Autowired
    private DeepseekConfig deepseekConfig;

    @Autowired
    private OssUploadService ossUploadService;

    @Autowired
    private OssConfig ossConfig;

    @Autowired
    private ConfigService configService;

    @Override
    public String generateCover(String title, String content, String prompt, boolean withTitle) {
        String finalPrompt = buildPrompt(title, content, prompt, withTitle);
        log.info("AI封面图提示词: {}", finalPrompt);

        byte[] imageBytes = callImageApi(finalPrompt);
        if (imageBytes == null || imageBytes.length == 0) {
            throw new RuntimeException("图像生成失败，API未返回图片数据");
        }

        String objectKey = buildObjectKey("jpg");
        String url = ossUploadService.uploadStream(new ByteArrayInputStream(imageBytes), objectKey, "image/jpeg");
        return appendCoverStyle(url);
    }

    /**
     * 组装最终提示词
     */
    private String buildPrompt(String title, String content, String prompt, boolean withTitle) {
        String scene;
        if (StringUtils.hasText(prompt)) {
            // 用户自定义画面描述优先
            scene = prompt.trim();
        } else {
            scene = buildSceneByAI(title, content);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Create a professional horizontal blog cover image, aspect ratio 7:3 (1680x720). ");
        sb.append("Scene description: ").append(scene).append(". ");
        sb.append("Modern flat illustration style, clean composition, harmonious color palette, "
                + "high detail, suitable as a website article header, no watermark, no border, no extra frames.");

        if (withTitle && StringUtils.hasText(title)) {
            sb.append(" Render the title text \"").append(cleanTitle(title))
                    .append("\" inside the image with elegant, large and highly readable typography, "
                            + "placed in a balanced position, do not distort the text.");
        } else {
            sb.append(" Do not include any text, letters, words, numbers, watermark or logo in the image.");
        }
        return sb.toString();
    }

    /**
     * 根据正文提炼画面描述（DeepSeek），失败时降级为正文片段
     */
    private String buildSceneByAI(String title, String content) {
        String brief = stripMarkdown(content);
        if (brief.length() > 2000) {
            brief = brief.substring(0, 2000);
        }

        String scene = summarizeSceneByAI(title, brief);
        if (StringUtils.hasText(scene)) {
            return scene;
        }

        // 降级：直接用正文片段描述
        String excerpt = brief.length() > 200 ? brief.substring(0, 200) : brief;
        StringBuilder fallback = new StringBuilder();
        fallback.append("A visual representation of the article \"")
                .append(StringUtils.hasText(title) ? cleanTitle(title) : "untitled")
                .append("\"");
        if (StringUtils.hasText(excerpt)) {
            fallback.append(", topic related to: ").append(excerpt);
        }
        return fallback.toString();
    }

    /**
     * 调用 DeepSeek 把正文提炼为一句英文画面描述
     */
    private String summarizeSceneByAI(String title, String brief) {
        if (!StringUtils.hasText(brief)) {
            return null;
        }
        try {
            JSONObject body = new JSONObject();
            body.set("model", StringUtils.hasText(deepseekConfig.getChatModel())
                    ? deepseekConfig.getChatModel() : "deepseek-chat");
            body.set("stream", false);
            body.set("temperature", 0.5);
            body.set("max_tokens", 512);
            // 画面描述无需思维链，直接关闭
            DeepseekThinkingUtils.applyThinking(body, deepseekConfig.isDisableThinking());

            String systemPrompt = "你是资深视觉设计师。请阅读用户的文章标题与正文，"
                    + "用一句不超过40个英文单词描述最适合作为该文章封面的画面（主体、氛围、配色倾向）。"
                    + "只输出这句话本身，不要解释，不要引号，不要任何多余文字。";
            String userPrompt = "标题：" + (StringUtils.hasText(title) ? title : "无") + "\n正文：" + brief;

            JSONObject systemMsg = new JSONObject();
            systemMsg.set("role", "system");
            systemMsg.set("content", systemPrompt);
            JSONObject userMsg = new JSONObject();
            userMsg.set("role", "user");
            userMsg.set("content", userPrompt);
            body.set("messages", new JSONObject[]{systemMsg, userMsg});

            try (HttpResponse response = HttpRequest.post(deepseekConfig.getBaseUrl() + "/chat/completions")
                    .header("Authorization", "Bearer " + deepseekConfig.getApiKey())
                    .header("Content-Type", "application/json")
                    .body(body.toString())
                    .timeout(60000)
                    .execute()) {
                if (!response.isOk()) {
                    log.warn("提炼画面描述失败: status={}, body={}", response.getStatus(), response.body());
                    return null;
                }
                JSONObject json = JSONUtil.parseObj(response.body());
                JSONObject choice = firstObject(json, "choices");
                if (choice == null) {
                    log.warn("提炼画面描述响应异常: {}", response.body());
                    return null;
                }
                JSONObject message = choice.getJSONObject("message");
                if (message == null) {
                    return null;
                }
                String scene = message.getStr("content");
                if (!StringUtils.hasText(scene)) {
                    return null;
                }
                return scene.replace("\n", " ").trim();
            }
        } catch (Exception e) {
            log.warn("提炼画面描述异常: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 兼容解析：目标字段可能是对象，也可能是数组（取数组第一个元素）
     * <p>
     * 不同的中转站返回结构不一致，如 choices/data 既可能是对象也可能是数组
     *
     * @param json 响应JSON
     * @param key  字段名
     * @return 字段对应的JSONObject，不存在时返回 null
     */
    private JSONObject firstObject(JSONObject json, String key) {
        Object value = json.get(key);
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            if (array.isEmpty()) {
                return null;
            }
            Object first = array.get(0);
            return first instanceof JSONObject ? (JSONObject) first : null;
        }
        if (value instanceof JSONObject) {
            return (JSONObject) value;
        }
        return null;
    }

    /**
     * 调用 GPT Image 图像生成接口
     */
    private byte[] callImageApi(String prompt) {
        String fullUrl = gptImageConfig.getApiUrl() + "/v1/images/generations";
        String model = StringUtils.hasText(gptImageConfig.getModel()) ? gptImageConfig.getModel() : "gpt-image-2";
        String size = StringUtils.hasText(gptImageConfig.getSize()) ? gptImageConfig.getSize() : "1680x720";
        int timeout = gptImageConfig.getTimeout() != null ? gptImageConfig.getTimeout() : 600000;

        try {
            // 优先要求返回 base64，避免中转站图片URL走境外域名下载过慢
            return requestImage(fullUrl, model, size, prompt, timeout, true);
        } catch (Exception e) {
            // 降级：中转站不支持 b64_json 时，改为请求图片URL
            log.warn("base64模式生成失败，降级为URL模式: {}", e.getMessage());
            return requestImage(fullUrl, model, size, prompt, timeout, false);
        }
    }

    /**
     * 发起一次图像生成请求
     *
     * @param useB64 是否请求 base64 返回
     * @return 图片字节
     */
    private byte[] requestImage(String fullUrl, String model, String size, String prompt,
                                int timeout, boolean useB64) {
        JSONObject body = new JSONObject();
        body.set("model", model);
        body.set("prompt", prompt);
        body.set("n", 1);
        body.set("size", size);
        body.set("output_format", "jpeg");
        if (useB64) {
            body.set("response_format", "b64_json");
        }

        try (HttpResponse response = HttpRequest.post(fullUrl)
                .header("Authorization", "Bearer " + gptImageConfig.getApiKey())
                .header("Content-Type", "application/json")
                .body(body.toString())
                .timeout(timeout)
                .execute()) {
            int status = response.getStatus();
            if (!response.isOk()) {
                log.error("GPT图像生成接口异常: status={}, body={}", status, response.body());
                throw new RuntimeException("图像生成失败: " + status);
            }

            String responseText = response.body();
            JSONObject json = JSONUtil.parseObj(responseText);
            if (json.containsKey("error")) {
                log.error("GPT图像生成返回错误: {}", responseText);
                throw new RuntimeException("图像生成失败: " + json.getStr("error"));
            }
            JSONObject data = firstObject(json, "data");
            if (data == null) {
                log.error("GPT图像生成响应异常: {}", responseText);
                throw new RuntimeException("图像生成失败，API返回异常");
            }

            String b64 = data.getStr("b64_json");
            if (StringUtils.hasText(b64)) {
                try {
                    // MIME 解码器可容忍换行/空白等字符，避免因格式差异解码失败
                    return Base64.getMimeDecoder().decode(b64);
                } catch (Exception e) {
                    log.error("base64图片解码失败: {}", e.getMessage());
                    throw new RuntimeException("图像生成失败，图片数据解析异常");
                }
            }

            String imageUrl = data.getStr("url");
            if (StringUtils.hasText(imageUrl)) {
                try (HttpResponse imgResponse = HttpRequest.get(imageUrl).timeout(timeout).execute()) {
                    return imgResponse.bodyBytes();
                } catch (Exception e) {
                    log.error("下载生成图片失败: {}", e.getMessage());
                    throw new RuntimeException("图像生成失败，图片下载失败");
                }
            }

            log.error("GPT图像生成响应中未找到图片: {}", responseText);
            throw new RuntimeException("图像生成失败，API返回异常");
        } catch (Exception e) {
            log.error("GPT图像生成请求异常: {}", e.getMessage());
            throw e instanceof RuntimeException ? (RuntimeException) e : new RuntimeException("图像生成失败: " + e.getMessage());
        }
    }

    /**
     * 生成OSS对象键：blog/年/月/随机串.jpg
     */
    private String buildObjectKey(String ext) {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        String folder = StringUtils.hasText(ossConfig.getUploadFolder()) ? ossConfig.getUploadFolder() : "blog";
        String randomStr = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return folder + "/" + now.getYear() + "/" + String.format("%02d", now.getMonthValue())
                + "/" + randomStr + "." + ext;
    }

    /**
     * 拼接OSS封面样式（?x-oss-process=style/cover）
     */
    private String appendCoverStyle(String url) {
        if (!StringUtils.hasText(url)) {
            return url;
        }
        String style = configService.getConfigByKey(KEY_OSS_STYLE_COVER, DEFAULT_COVER_STYLE);
        if (!StringUtils.hasText(style)) {
            style = DEFAULT_COVER_STYLE;
        }
        if (url.contains("x-oss-process")) {
            return url;
        }
        return url + style;
    }

    /**
     * 清理标题中的引号等特殊字符，避免干扰提示词
     */
    private String cleanTitle(String title) {
        return title.replace("\"", "'").replace("\r", " ").replace("\n", " ").trim();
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
}
