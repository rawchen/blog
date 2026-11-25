package com.rawchen.blog.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 图片代理控制器 - 用于绑过防盗链
 *
 * @author RawChen
 */
@Slf4j
@Api(tags = "图片代理")
@RestController
@RequestMapping("/api/image")
public class ImageProxyController {

    /**
     * 单张图片最大允许体积（字节），默认 10MB。
     * 代理接口是公开的，没有上限时任何人都能通过它把超大文件读进堆内存。
     */
    private static final long MAX_IMAGE_BYTES = 10 * 1024 * 1024L;

    /**
     * 最大跟随重定向次数，避免被重定向链拖住
     */
    private static final int MAX_REDIRECTS = 3;

    private static final Set<String> ALLOWED_TYPES = new HashSet<>(Arrays.asList(
            "image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp", "image/svg+xml"
    ));

    /**
     * 域名白名单，逗号分隔。留空表示不限制域名。
     *
     * <p>朋友圈（RSS）拉取的图片来源不可预知，因此默认放开，
     * 仅通过「体积上限」和「内网地址拦截」来限制资源滥用。
     * 如果站点不再需要代理任意外部图片，可通过
     * {@code blog.image-proxy.allowed-domains} 配置白名单收紧。
     */
    @Value("${blog.image-proxy.allowed-domains:}")
    private String allowedDomains;

    @ApiOperation("图片代理")
    @GetMapping("/proxy")
    public ResponseEntity<byte[]> proxyImage(@RequestParam String url) {
        if (!StringUtils.hasText(url)) {
            return ResponseEntity.badRequest().build();
        }

        // 安全检查：验证URL格式
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return ResponseEntity.badRequest().build();
        }

        String target = url;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            URL imageUrl;
            try {
                imageUrl = new URL(target);
            } catch (Exception e) {
                return ResponseEntity.badRequest().build();
            }

            // 域名白名单（可选）
            if (!isAllowedDomain(imageUrl.getHost())) {
                log.warn("[ImageProxy] 域名不在白名单内，已拒绝: {}", imageUrl.getHost());
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }

            // 禁止代理到内网/回环地址，避免 SSRF
            if (isInternalHost(imageUrl.getHost())) {
                log.warn("[ImageProxy] 拒绝代理内网地址: {}", imageUrl.getHost());
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }

            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) imageUrl.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(30000);
                // 手动处理重定向，以便对每一跳都做域名与内网校验
                connection.setInstanceFollowRedirects(false);

                // 设置请求头模拟浏览器
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/148.0.0.0 Safari/537.36");
                connection.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8");
                connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8,ja;q=0.7");
                connection.setRequestProperty("Connection", "keep-alive");
                // Chrome 安全头
                connection.setRequestProperty("sec-ch-ua", "\"Chromium\";v=\"148\", \"Google Chrome\";v=\"148\", \"Not/A)Brand\";v=\"99\"");
                connection.setRequestProperty("sec-ch-ua-mobile", "?0");
                connection.setRequestProperty("sec-ch-ua-platform", "\"macOS\"");
                connection.setRequestProperty("Sec-Fetch-Dest", "image");
                connection.setRequestProperty("Sec-Fetch-Mode", "no-cors");
                connection.setRequestProperty("Sec-Fetch-Site", "same-site");
                // Referer 设置为主站域名（去掉pic.等CDN前缀）
                String host = imageUrl.getHost();
                String mainHost = host.replaceFirst("^(pic|img|cdn|static)\\.", "");
                String referer = imageUrl.getProtocol() + "://" + mainHost + "/";
                connection.setRequestProperty("Referer", referer);

                int responseCode = connection.getResponseCode();
                log.debug("[ImageProxy] URL: {} -> Response: {}", target, responseCode);

                if (isRedirect(responseCode)) {
                    String location = connection.getHeaderField("Location");
                    if (!StringUtils.hasText(location)) {
                        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
                    }
                    try {
                        target = new URL(imageUrl, location).toString();
                    } catch (Exception e) {
                        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
                    }
                    continue;
                }

                if (responseCode != HttpURLConnection.HTTP_OK) {
                    return ResponseEntity.status(responseCode).build();
                }

                // 先用 Content-Length 快速拒绝超大文件
                long contentLength = connection.getContentLengthLong();
                if (contentLength > MAX_IMAGE_BYTES) {
                    log.warn("[ImageProxy] 图片体积超过上限({} bytes)，已拒绝: {}", MAX_IMAGE_BYTES, target);
                    return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
                }

                String contentType = connection.getContentType();
                if (contentType == null || !ALLOWED_TYPES.stream().anyMatch(contentType::contains)) {
                    contentType = "image/jpeg"; // 默认
                }

                // 读取图片数据，读取过程中同样限制体积，防止 Content-Length 不可信
                byte[] data = readBounded(connection.getInputStream());

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.parseMediaType(contentType.split(";")[0].trim()));
                headers.setContentLength(data.length);
                // 缓存1天
                headers.setCacheControl("public, max-age=86400");

                return new ResponseEntity<>(data, headers, HttpStatus.OK);
            } catch (TooLargeException e) {
                log.warn("[ImageProxy] 图片体积超过上限({} bytes)，已拒绝: {}", MAX_IMAGE_BYTES, target);
                return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
            } catch (Exception e) {
                log.error("[ImageProxy] 代理图片失败: {}", target, e);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }

        // 重定向次数过多
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
    }

    /**
     * 读取响应体，超过 {@link #MAX_IMAGE_BYTES} 立即中断
     */
    private byte[] readBounded(InputStream inputStream) throws IOException {
        try (InputStream is = inputStream; ByteArrayOutputStream buffer = new ByteArrayOutputStream(16 * 1024)) {
            byte[] temp = new byte[8192];
            long total = 0;
            int n;
            while ((n = is.read(temp)) != -1) {
                total += n;
                if (total > MAX_IMAGE_BYTES) {
                    throw new TooLargeException();
                }
                buffer.write(temp, 0, n);
            }
            return buffer.toByteArray();
        }
    }

    private boolean isRedirect(int responseCode) {
        return responseCode == HttpURLConnection.HTTP_MOVED_PERM
                || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                || responseCode == HttpURLConnection.HTTP_SEE_OTHER
                || responseCode == 307
                || responseCode == 308;
    }

    /**
     * 域名白名单校验。未配置白名单时不做限制。
     */
    private boolean isAllowedDomain(String host) {
        if (!StringUtils.hasText(allowedDomains)) {
            return true;
        }
        if (!StringUtils.hasText(host)) {
            return false;
        }
        String h = host.toLowerCase();
        for (String raw : allowedDomains.split(",")) {
            String domain = raw.trim().toLowerCase();
            if (domain.isEmpty()) {
                continue;
            }
            if (h.equals(domain) || h.endsWith("." + domain)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断 host 是否指向内网/回环地址，用于阻断 SSRF
     */
    private boolean isInternalHost(String host) {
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
     * 图片体积超限信号
     */
    private static class TooLargeException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
