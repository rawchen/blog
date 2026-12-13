package com.rawchen.blog.service.music;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.rawchen.blog.vo.MusicVO;
import lombok.extern.slf4j.Slf4j;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 音乐平台基类
 *
 * <p>封装各平台共用的 HTTP 请求、JSON 解析、VO 构造等逻辑，
 * 子类只需实现各平台特有的接口地址与数据格式。</p>
 *
 * @author RawChen
 */
@Slf4j
public abstract class AbstractMusicPlatform implements MusicPlatform {

    /**
     * 默认返回条数
     */
    protected static final int DEFAULT_LIMIT = 30;

    /**
     * 请求超时（毫秒）
     */
    protected static final int TIMEOUT = 20000;

    /**
     * 拼接查询串
     *
     * @param params 参数
     * @return url 编码后的查询串
     */
    protected String buildQuery(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(urlEncode(entry.getKey())).append('=').append(urlEncode(entry.getValue()));
        }
        return sb.toString();
    }

    /**
     * URL 编码
     */
    protected String urlEncode(Object value) {
        if (value == null) {
            return "";
        }
        try {
            return URLEncoder.encode(String.valueOf(value), StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    /**
     * GET 请求，返回原始文本
     *
     * @param url     完整地址（不含查询串）
     * @param query   查询参数
     * @param headers 请求头
     */
    protected String getText(String url, Map<String, Object> query, Map<String, String> headers) {
        String fullUrl = url;
        String qs = buildQuery(query);
        if (StrUtil.isNotBlank(qs)) {
            fullUrl = url + (url.contains("?") ? "&" : "?") + qs;
        }
        try (HttpResponse response = HttpRequest.get(fullUrl)
                .headerMap(headers, true)
                .timeout(TIMEOUT)
                .execute()) {
            String body = response.body();
            int status = response.getStatus();
            if (status < 200 || status >= 300) {
                log.warn("[{}] HTTP响应异常: url={}, status={}, body={}",
                        source(), fullUrl, status, previewText(body));
            }
            return body;
        } catch (Exception e) {
            log.error("[{}] GET请求失败: url={}", source(), fullUrl, e);
            return "";
        }
    }

    /**
     * GET 请求并解析 JSON
     */
    protected JSONObject getJson(String url, Map<String, Object> query, Map<String, String> headers) {
        return parseJson(getText(url, query, headers));
    }

    /**
     * POST 请求（JSON body），返回原始文本
     */
    protected String postText(String url, String body, Map<String, String> headers) {
        try (HttpResponse response = HttpRequest.post(url)
                .headerMap(headers, true)
                .body(body)
                .timeout(TIMEOUT)
                .execute()) {
            String responseBody = response.body();
            int status = response.getStatus();
            if (status < 200 || status >= 300) {
                log.warn("[{}] HTTP响应异常: url={}, status={}, body={}",
                        source(), url, status, previewText(responseBody));
            }
            return responseBody;
        } catch (Exception e) {
            log.error("[{}] POST请求失败: url={}", source(), url, e);
            return "";
        }
    }

    /**
     * POST 请求（JSON body）并解析 JSON
     */
    protected JSONObject postJson(String url, String body, Map<String, String> headers) {
        return parseJson(postText(url, body, headers));
    }

    /**
     * 解析 JSON，失败返回空对象
     */
    protected JSONObject parseJson(String text) {
        if (StrUtil.isBlank(text)) {
            return new JSONObject();
        }
        String normalized = text.trim();
        while (normalized.startsWith("\uFEFF")) {
            normalized = normalized.substring(1).trim();
        }
        if (normalized.isEmpty()) {
            return new JSONObject();
        }
        try {
            return JSONUtil.parseObj(normalized);
        } catch (Exception e) {
            log.warn("[{}] JSON解析失败: {}, 响应前缀={}",
                    source(), e.getMessage(), previewText(normalized));
            return new JSONObject();
        }
    }

    /**
     * 截取响应正文前缀，便于定位上游返回的 HTML/风控页
     */
    private String previewText(String text) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        String oneLine = text.replace('\r', ' ').replace('\n', ' ');
        return oneLine.length() <= 200 ? oneLine : oneLine.substring(0, 200) + "...";
    }

    /**
     * 将 http 链接升级为 https
     *
     * <p>各平台 CDN 多数返回 http，站点为 https 时会被浏览器按混合内容拦截，
     * 这里统一在出口处升级。</p>
     */
    protected String toHttps(String url) {
        if (StrUtil.isBlank(url)) {
            return url;
        }
        if (url.startsWith("http://")) {
            return "https://" + url.substring("http://".length());
        }
        return url;
    }

    /**
     * Base64 解码（酷狗 / 腾讯的歌词均为 base64 编码）
     */
    protected String decodeBase64(String text) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        try {
            return new String(Base64.getDecoder().decode(text), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("[{}] Base64解码失败", source());
            return "";
        }
    }

    /**
     * 解码 HTML 实体（腾讯歌词中会出现 &apos; 等实体）
     */
    protected String decodeHtmlEntities(String text) {
        if (StrUtil.isBlank(text)) {
            return text;
        }
        String decoded = text
                .replace("&apos;", "'")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ");
        // 数字实体，如 &#39; &#x27;
        decoded = replaceEntities(decoded, Pattern.compile("&#(\\d+);"), true);
        decoded = replaceEntities(decoded, Pattern.compile("&#x([0-9a-fA-F]+);"), false);
        return decoded;
    }

    /**
     * 将形如 &#39; / &#x27; 的实体替换为对应字符
     *
     * @param text     原始文本
     * @param pattern  匹配模式，第 1 组为编码
     * @param decimal  true 表示十进制编码，false 表示十六进制
     */
    private String replaceEntities(String text, Pattern pattern, boolean decimal) {
        Matcher matcher = pattern.matcher(text);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            String code = matcher.group(1);
            int value;
            try {
                value = decimal ? Integer.parseInt(code) : Integer.parseInt(code, 16);
            } catch (NumberFormatException e) {
                continue;
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf((char) value)));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * 创建带平台标识的歌曲 VO
     */
    protected MusicVO newSong() {
        MusicVO vo = new MusicVO();
        vo.setSource(source());
        return vo;
    }

    /**
     * 填充歌词地址（前端播放器直接按该地址拉取 LRC 文本）
     */
    protected void fillLrc(MusicVO vo) {
        if (vo != null && StrUtil.isNotBlank(vo.getId())) {
            vo.setLrc("/api/music/lyric/" + vo.getId() + "/text?source=" + source());
        }
    }
}
