package com.rawchen.blog.util;

import lombok.Data;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.util.ArrayList;
import java.util.List;

/**
 * OPML解析工具
 * <p>
 * FreshRSS / Tiny Tiny RSS 等阅读器均支持导出 OPML，
 * 通过解析 OPML 可以快速完成订阅源迁移。
 *
 * @author RawChen
 */
public class OpmlImporter {

    private OpmlImporter() {
    }

    /**
     * 解析OPML内容
     *
     * @param xml OPML文本
     * @return 订阅源列表
     */
    public static List<OpmlEntry> parse(String xml) {
        List<OpmlEntry> entries = new ArrayList<>();
        if (xml == null || xml.trim().isEmpty()) {
            return entries;
        }

        Document document;
        try {
            document = Jsoup.parse(xml, "", Parser.xmlParser());
        } catch (Exception e) {
            return entries;
        }

        Element body = document.selectFirst("body");
        Element root = body != null ? body : document;
        parseOutline(root, "默认", entries);
        return entries;
    }

    /**
     * 递归解析outline节点
     */
    private static void parseOutline(Element parent, String category, List<OpmlEntry> entries) {
        for (Element element : parent.children()) {
            if (!"outline".equalsIgnoreCase(element.tagName())) {
                continue;
            }

            String xmlUrl = element.attr("xmlUrl").trim();
            String htmlUrl = element.attr("htmlUrl").trim();
            String title = element.attr("title").trim();
            if (title.isEmpty()) {
                title = element.attr("text").trim();
            }

            if (!xmlUrl.isEmpty()) {
                entries.add(new OpmlEntry(xmlUrl, title, htmlUrl, category));
            }

            // 没有 xmlUrl 的 outline 视为分组，其子节点继承该分组名
            String childCategory = xmlUrl.isEmpty() && !title.isEmpty() ? title : category;
            parseOutline(element, childCategory, entries);
        }
    }

    /**
     * OPML订阅源条目
     */
    @Data
    public static class OpmlEntry {

        /**
         * 订阅地址
         */
        private String url;

        /**
         * 标题
         */
        private String title;

        /**
         * 站点首页
         */
        private String siteUrl;

        /**
         * 分组
         */
        private String category;

        public OpmlEntry() {
        }

        public OpmlEntry(String url, String title, String siteUrl, String category) {
            this.url = url;
            this.title = title;
            this.siteUrl = siteUrl;
            this.category = category;
        }
    }
}
