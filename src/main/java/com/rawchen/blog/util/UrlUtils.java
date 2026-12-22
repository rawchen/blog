package com.rawchen.blog.util;

import org.springframework.util.StringUtils;

import java.net.MalformedURLException;
import java.net.URL;

/**
 * URL处理工具
 * <p>
 * 提供URL规范化、相对地址补全以及内网地址识别（SSRF防护）等能力
 *
 * @author RawChen
 */
public class UrlUtils {

    private UrlUtils() {
    }

    /**
     * 规范化URL：补全协议、去除首尾空白
     *
     * @return 规范化后的URL，非法时返回null
     */
    public static String normalize(String url) {
        if (!StringUtils.hasText(url)) {
            return null;
        }
        String value = url.trim();
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://" + value;
        }
        try {
            new URL(value);
        } catch (MalformedURLException e) {
            return null;
        }
        return value;
    }

    /**
     * 从URL中提取站点首页（scheme://host/）
     */
    public static String homeUrl(String url) {
        String normalized = normalize(url);
        if (normalized == null) {
            return null;
        }
        try {
            URL parsed = new URL(normalized);
            return parsed.getProtocol() + "://" + parsed.getHost()
                    + (parsed.getPort() > 0 ? ":" + parsed.getPort() : "") + "/";
        } catch (MalformedURLException e) {
            return null;
        }
    }

    /**
     * 将相对地址补全为绝对地址
     *
     * @param baseUrl 基准地址（站点首页）
     * @param href    页面中解析出的地址
     * @return 绝对地址，无法解析时返回null
     */
    public static String resolve(String baseUrl, String href) {
        if (!StringUtils.hasText(href)) {
            return null;
        }
        String value = href.trim();
        if (value.startsWith("//")) {
            value = "https:" + value;
        }
        try {
            return new URL(new URL(baseUrl), value).toString();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    /**
     * 判断 host 是否指向内网/回环地址，用于阻断 SSRF
     */
    public static boolean isInternalHost(String host) {
        if (!StringUtils.hasText(host)) {
            return true;
        }
        String h = host.toLowerCase().trim();
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        if ("localhost".equals(h) || "::1".equals(h) || "0:0:0:0:0:0:0:1".equals(h)) {
            return true;
        }
        // IPv6 唯一本地地址 fc00::/7 与链路本地地址 fe80::/10
        if (h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80:")) {
            return true;
        }
        if (!h.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
            return false;
        }
        String[] parts = h.split("\\.");
        int first = Integer.parseInt(parts[0]);
        int second = Integer.parseInt(parts[1]);
        if (first == 0 || first == 10 || first == 127) {
            return true;
        }
        if (first == 192 && second == 168) {
            return true;
        }
        if (first == 172 && second >= 16 && second <= 31) {
            return true;
        }
        return first == 169 && second == 254;
    }

    /**
     * 判断URL是否指向内网地址
     */
    public static boolean isInternalUrl(String url) {
        String normalized = normalize(url);
        if (normalized == null) {
            return true;
        }
        try {
            return isInternalHost(new URL(normalized).getHost());
        } catch (MalformedURLException e) {
            return true;
        }
    }
}
