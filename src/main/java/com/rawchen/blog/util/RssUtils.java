package com.rawchen.blog.util;

import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RSS解析与内容处理工具
 *
 * @author RawChen
 */
public class RssUtils {

    /**
     * XML声明中的编码
     */
    private static final Pattern XML_ENCODING_PATTERN =
            Pattern.compile("(?i)<\\?xml[^>]*encoding\\s*=\\s*[\"']([^\"']+)[\"']");

    /**
     * XML声明中的编码（用于替换时保留其他属性）
     */
    private static final Pattern XML_ENCODING_REPLACE_PATTERN =
            Pattern.compile("(?i)(<\\?xml[^>]*?encoding\\s*=\\s*[\"'])([^\"']+)([\"'])");

    /**
     * HTML meta标签中的编码
     */
    private static final Pattern META_CHARSET_PATTERN =
            Pattern.compile("(?i)charset\\s*=\\s*[\"']?([\\w\\-]+)");

    /**
     * 替换非法字符
     */
    private static final Pattern ILLEGAL_XML_PATTERN =
            Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]");

    private RssUtils() {
    }

    /**
     * 计算md5十六进制摘要
     */
    public static String md5(String text) {
        if (text == null) {
            return null;
        }
        return DigestUtils.md5DigestAsHex(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 去除HTML标签并反转义常用实体
     */
    public static String stripHtml(String html) {
        if (html == null) {
            return "";
        }
        String text = ILLEGAL_XML_PATTERN.matcher(html).replaceAll("");
        text = text.replaceAll("(?i)<br\\s*/?>", " ");
        text = text.replaceAll("(?i)</p>", " ");
        text = text.replaceAll("<[^>]+>", "");
        text = text.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'");
        return text.replaceAll("\\s+", " ").trim();
    }

    /**
     * 截断文本
     */
    public static String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }

    /**
     * 提取正文中的首张图片（过滤base64内联图）
     */
    public static String extractFirstImage(String html) {
        if (html == null) {
            return null;
        }
        int imgIdx = html.indexOf("<img");
        if (imgIdx == -1) {
            return null;
        }
        int srcIdx = html.indexOf("src", imgIdx);
        if (srcIdx == -1) {
            return null;
        }
        int start = html.indexOf("\"", srcIdx);
        if (start == -1) {
            start = html.indexOf("'", srcIdx);
        }
        if (start == -1) {
            return null;
        }
        int end = html.indexOf("\"", start + 1);
        if (end == -1) {
            end = html.indexOf("'", start + 1);
        }
        if (end == -1) {
            return null;
        }
        String src = html.substring(start + 1, end).trim();
        if (src.isEmpty() || src.startsWith("data:")) {
            return null;
        }
        return src;
    }

    /**
     * 探测内容编码，优先取XML声明，其次取HTML meta
     */
    public static String detectCharset(byte[] body) {
        if (body == null || body.length == 0) {
            return StandardCharsets.UTF_8.name();
        }
        int len = Math.min(body.length, 4096);
        String head = new String(body, 0, len, StandardCharsets.ISO_8859_1);

        Matcher xmlMatcher = XML_ENCODING_PATTERN.matcher(head);
        if (xmlMatcher.find()) {
            return normalizeCharsetName(xmlMatcher.group(1));
        }
        Matcher metaMatcher = META_CHARSET_PATTERN.matcher(head);
        if (metaMatcher.find()) {
            return normalizeCharsetName(metaMatcher.group(1));
        }
        return StandardCharsets.UTF_8.name();
    }

    /**
     * 将字节内容按指定编码转成UTF-8字节，并修正XML声明中的编码声明
     */
    public static byte[] toUtf8Bytes(byte[] body, String charset) {
        try {
            String text = new String(body, charset);
            text = XML_ENCODING_REPLACE_PATTERN.matcher(text).replaceAll("$1UTF-8$3");
            return text.getBytes(StandardCharsets.UTF_8);
        } catch (Exception e) {
            return body;
        }
    }

    /**
     * 判断文本是否存在明显的乱码（大量替换字符）
     */
    public static boolean looksGarbled(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        int replacement = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\uFFFD') {
                replacement++;
            }
        }
        return replacement > 0 && replacement * 2 > text.length();
    }

    /**
     * 规范化编码名称，GB2312/GBK 统一按 GBK 处理
     */
    private static String normalizeCharsetName(String name) {
        if (name == null) {
            return StandardCharsets.UTF_8.name();
        }
        String value = name.trim().toUpperCase();
        if ("GB2312".equals(value) || "GB_2312-80".equals(value) || "EUC-CN".equals(value)) {
            return "GBK";
        }
        if ("ISO-8859-1".equals(value) || "LATIN1".equals(value)) {
            return "ISO-8859-1";
        }
        return value;
    }
}
