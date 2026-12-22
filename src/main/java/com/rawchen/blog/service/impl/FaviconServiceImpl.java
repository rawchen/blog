package com.rawchen.blog.service.impl;

import com.rawchen.blog.config.OssConfig;
import com.rawchen.blog.service.FaviconService;
import com.rawchen.blog.service.OssUploadService;
import com.rawchen.blog.util.RssUtils;
import com.rawchen.blog.util.UrlUtils;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Base64;
import java.util.Locale;

/**
 * 站点图标服务实现
 * <p>
 * 1. 抓取站点首页HTML，用jsoup解析&lt;link rel="icon"&gt;系列声明，
 * 取优先级最高的图标（icon &gt; shortcut icon &gt; apple-touch-icon &gt; fluid-icon &gt; mask-icon）；
 * 2. 页面未声明图标时回退到站点根目录下的 /favicon.ico；
 * 3. 图标下载后转存到OSS，objectKey形如 blog/favicons/{md5(host)前8位}.ico，
 * 与FreshRSS的实体文件存储方式一致，但落到OSS上，不再占用服务器磁盘；
 * 4. 全部请求均拦截内网地址，防止SSRF。
 *
 * @author RawChen
 */
@Slf4j
@Service
public class FaviconServiceImpl implements FaviconService {

    /**
     * 首页HTML最大允许体积（字节），避免超大页面撑爆内存
     */
    private static final int MAX_HTML_BYTES = 1024 * 1024;

    /**
     * 图标最大允许体积（字节）
     */
    private static final int MAX_ICON_BYTES = 2 * 1024 * 1024;

    /**
     * 最大跟随重定向次数
     */
    private static final int MAX_REDIRECTS = 3;

    private static final int CONNECT_TIMEOUT = 8000;

    private static final int READ_TIMEOUT = 10000;

    /**
     * 单次图标解析的总时间预算（毫秒），避免拖慢新增订阅源接口
     */
    private static final long TOTAL_BUDGET_MS = 20000L;

    private static final String USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static final String ACCEPT_HTML =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";

    private static final String ACCEPT_IMAGE = "image/avif,image/webp,image/png,image/*,*/*;q=0.8";

    @Autowired
    private OssUploadService ossUploadService;

    @Autowired
    private OssConfig ossConfig;

    /**
     * 是否启用图标自动解析
     */
    @Value("${blog.rss.favicon.enabled:true}")
    private boolean enabled;

    @Override
    public String resolveAndStore(String siteUrl) {
        if (!enabled) {
            return null;
        }
        String homeUrl = toHomeUrl(siteUrl);
        if (homeUrl == null) {
            return null;
        }

        try {
            long deadline = System.currentTimeMillis() + TOTAL_BUDGET_MS;
            String iconUrl = resolveIconUrl(homeUrl, deadline);
            if (iconUrl == null) {
                log.info("站点[{}]未解析到图标声明", homeUrl);
                return null;
            }
            return store(iconUrl, homeUrl, deadline);
        } catch (Exception e) {
            log.warn("解析站点图标失败[{}]: {}", homeUrl, e.getMessage());
            return null;
        }
    }

    @Override
    public String resolveIconUrl(String siteUrl) {
        String homeUrl = toHomeUrl(siteUrl);
        if (homeUrl == null) {
            return null;
        }
        return resolveIconUrl(homeUrl, System.currentTimeMillis() + TOTAL_BUDGET_MS);
    }

    /**
     * 解析站点首页中的图标声明
     *
     * @param deadline 截止时间戳，超过后放弃后续请求
     */
    private String resolveIconUrl(String homeUrl, long deadline) {
        try {
            ByteContent page = fetch(homeUrl, MAX_HTML_BYTES, ACCEPT_HTML, deadline);
            Document document = Jsoup.parse(
                    new ByteArrayInputStream(page.getData()), null, homeUrl);
            String iconUrl = extractIconUrl(document, homeUrl);
            if (iconUrl == null) {
                // 页面未声明图标，回退到站点根目录下的 favicon.ico
                iconUrl = UrlUtils.resolve(homeUrl, "/favicon.ico");
            }
            return iconUrl;
        } catch (Exception e) {
            log.warn("抓取站点首页失败[{}]: {}", homeUrl, e.getMessage());
            return null;
        }
    }

    // ==================================================================
    // 内部方法
    // ==================================================================

    /**
     * 从首页HTML中挑选优先级最高的图标声明
     */
    private String extractIconUrl(Document document, String baseUrl) {
        Element best = null;
        int bestScore = 0;
        long bestArea = 0;

        Elements links = document.select("link[href]");
        for (Element element : links) {
            String rel = element.attr("rel").trim();
            if (!StringUtils.hasText(rel)) {
                continue;
            }
            int score = 0;
            for (String token : rel.toLowerCase(Locale.ROOT).split("\\s+")) {
                score = Math.max(score, scoreRel(token));
            }
            if (score <= 0) {
                continue;
            }
            long area = parseSizes(element.attr("sizes"));
            if (score > bestScore || (score == bestScore && area > bestArea)) {
                best = element;
                bestScore = score;
                bestArea = area;
            }
        }

        if (best == null) {
            return null;
        }
        String href = best.attr("href").trim();
        if (!StringUtils.hasText(href) || href.startsWith("data:,")) {
            return null;
        }
        // 内联data URI图标直接返回，交由存储阶段解码
        if (href.startsWith("data:")) {
            return href;
        }
        // 优先使用页面<base>标签指定的基准地址
        String base = document.baseUri();
        if (!StringUtils.hasText(base)) {
            base = baseUrl;
        }
        return UrlUtils.resolve(base, href);
    }

    /**
     * 图标声明rel的优先级评分，数值越大越优先
     */
    private int scoreRel(String token) {
        switch (token) {
            case "icon":
                return 100;
            case "shortcut":
                return 0;
            case "apple-touch-icon-precomposed":
                return 92;
            case "apple-touch-icon":
                return 90;
            case "fluid-icon":
                return 80;
            case "mask-icon":
                return 70;
            case "apple-touch-startup-image":
                return 40;
            default:
                return token.contains("icon") ? 60 : 0;
        }
    }

    /**
     * 解析sizes属性中的像素面积，用于同优先级时优先选择大尺寸图标
     */
    private long parseSizes(String sizes) {
        if (!StringUtils.hasText(sizes)) {
            return 0;
        }
        String value = sizes.trim().toLowerCase(Locale.ROOT);
        if ("any".equals(value)) {
            return Long.MAX_VALUE;
        }
        int idx = value.indexOf('x');
        if (idx <= 0) {
            return 0;
        }
        try {
            long width = Long.parseLong(value.substring(0, idx).trim());
            long height = Long.parseLong(value.substring(idx + 1).trim());
            return width * height;
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * 下载图标并转存到OSS
     */
    private String store(String iconUrl, String homeUrl, long deadline) throws IOException {
        byte[] data;
        String contentType;
        String ext;

        if (iconUrl.startsWith("data:")) {
            // 内联图标：data:image/png;base64,xxxx
            DataUri uri = parseDataUri(iconUrl);
            if (uri == null) {
                return null;
            }
            data = uri.getData();
            contentType = uri.getContentType();
            ext = resolveExt(contentType, null);
        } else {
            ByteContent content = fetch(iconUrl, MAX_ICON_BYTES, ACCEPT_IMAGE, deadline);
            data = content.getData();
            contentType = content.getContentType();
            ext = resolveExt(contentType, iconUrl);
        }

        if (data == null || data.length == 0) {
            log.warn("站点[{}]图标内容为空", homeUrl);
            return null;
        }

        String objectKey = buildObjectKey(homeUrl, ext);
        try {
            String ossUrl = ossUploadService.uploadStream(
                    new ByteArrayInputStream(data), objectKey, contentType);
            log.info("站点图标已转存OSS: {} -> {}", iconUrl, ossUrl);
            return ossUrl;
        } catch (Exception e) {
            // OSS不可用时降级为直连原始图标地址，保证前台仍能显示
            log.warn("站点图标转存OSS失败[{}]: {}，降级为原始地址", iconUrl, e.getMessage());
            return iconUrl.startsWith("data:") ? null : iconUrl;
        }
    }

    /**
     * 构建OSS对象键：{uploadFolder}/favicons/{host的md5前8位}.{ext}
     */
    private String buildObjectKey(String homeUrl, String ext) {
        String host;
        try {
            host = new URL(homeUrl).getHost();
        } catch (Exception e) {
            host = homeUrl;
        }
        String hash = RssUtils.md5(host == null ? homeUrl : host);
        if (hash == null || hash.length() < 8) {
            hash = RssUtils.md5(homeUrl);
        }
        String folder = ossConfig.getUploadFolder();
        if (!StringUtils.hasText(folder)) {
            folder = "blog";
        }
        folder = folder.replaceAll("^/+|/+$", "");
        return folder + "/favicons/" + hash.substring(0, 8) + "." + ext;
    }

    /**
     * 根据内容类型与URL后缀确定文件扩展名
     */
    private String resolveExt(String contentType, String url) {
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (type.contains("x-icon") || type.contains("vnd.microsoft.icon")) {
            return "ico";
        }
        if (type.contains("svg")) {
            return "svg";
        }
        if (type.contains("png")) {
            return "png";
        }
        if (type.contains("gif")) {
            return "gif";
        }
        if (type.contains("webp")) {
            return "webp";
        }
        if (type.contains("jpeg") || type.contains("jpg")) {
            return "jpg";
        }
        if (url != null) {
            String path = url;
            int queryIdx = path.indexOf('?');
            if (queryIdx > 0) {
                path = path.substring(0, queryIdx);
            }
            int dotIdx = path.lastIndexOf('.');
            if (dotIdx > 0 && dotIdx < path.length() - 1) {
                String ext = path.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
                if (ext.matches("[a-z0-9]{1,5}") && !ext.matches("\\d{1,5}")) {
                    return ext;
                }
            }
        }
        return "ico";
    }

    /**
     * 解析data URI图标
     */
    private DataUri parseDataUri(String dataUri) {
        int commaIdx = dataUri.indexOf(',');
        if (commaIdx < 0) {
            return null;
        }
        String meta = dataUri.substring(5, commaIdx);
        String payload = dataUri.substring(commaIdx + 1);
        String contentType = meta.contains(";") ? meta.substring(0, meta.indexOf(';')) : meta;
        try {
            byte[] data = Base64.getMimeDecoder().decode(payload);
            return new DataUri(data, contentType);
        } catch (Exception e) {
            log.warn("解析内联图标失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 将站点地址转换为首页地址
     */
    private String toHomeUrl(String siteUrl) {
        if (!StringUtils.hasText(siteUrl)) {
            return null;
        }
        String normalized = UrlUtils.normalize(siteUrl);
        if (normalized == null) {
            return null;
        }
        if (UrlUtils.isInternalUrl(normalized)) {
            log.warn("站点地址指向内网，已跳过: {}", normalized);
            return null;
        }
        return UrlUtils.homeUrl(normalized);
    }

    /**
     * 抓取远程内容，手动跟随重定向并逐跳校验内网地址
     */
    private ByteContent fetch(String url, int maxBytes, String accept, long deadline) throws IOException {
        String current = url;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            long remain = deadline - System.currentTimeMillis();
            if (remain <= 0) {
                throw new IOException("图标解析超时");
            }
            URL target = new URL(current);
            if (UrlUtils.isInternalHost(target.getHost())) {
                throw new IOException("目标地址指向内网，已拒绝: " + target.getHost());
            }
            HttpURLConnection connection = (HttpURLConnection) target.openConnection();
            try {
                connection.setRequestMethod("GET");
                connection.setConnectTimeout((int) Math.min(CONNECT_TIMEOUT, remain));
                connection.setReadTimeout((int) Math.min(READ_TIMEOUT, remain));
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setRequestProperty("Accept", accept);
                connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
                connection.setRequestProperty("Referer",
                        target.getProtocol() + "://" + target.getHost() + "/");

                int code = connection.getResponseCode();
                if (isRedirect(code)) {
                    String location = connection.getHeaderField("Location");
                    if (!StringUtils.hasText(location)) {
                        throw new IOException("重定向响应缺少Location: " + current);
                    }
                    current = new URL(target, location).toString();
                    continue;
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IOException("HTTP " + code + ": " + current);
                }
                byte[] data = readBounded(connection.getInputStream(), maxBytes);
                return new ByteContent(data, connection.getContentType());
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("重定向次数过多: " + url);
    }

    /**
     * 读取响应体，超过上限立即中断
     */
    private byte[] readBounded(InputStream inputStream, int maxBytes) throws IOException {
        try (InputStream is = inputStream;
             ByteArrayOutputStream buffer = new ByteArrayOutputStream(8192)) {
            byte[] temp = new byte[8192];
            long total = 0;
            int n;
            while ((n = is.read(temp)) != -1) {
                total += n;
                if (total > maxBytes) {
                    throw new IOException("内容超过体积上限: " + maxBytes + " bytes");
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
     * 远程内容
     */
    private static class ByteContent {
        private final byte[] data;
        private final String contentType;

        ByteContent(byte[] data, String contentType) {
            this.data = data;
            this.contentType = contentType;
        }

        byte[] getData() {
            return data;
        }

        String getContentType() {
            return contentType;
        }
    }

    /**
     * 内联图标
     */
    private static class DataUri {
        private final byte[] data;
        private final String contentType;

        DataUri(byte[] data, String contentType) {
            this.data = data;
            this.contentType = contentType;
        }

        byte[] getData() {
            return data;
        }

        String getContentType() {
            return contentType;
        }
    }
}
