package com.rawchen.blog.service;

/**
 * 站点图标服务接口
 * <p>
 * 通过抓取站点首页HTML解析&lt;link rel="icon"&gt;声明获取真实图标地址，
 * 并将图标转存到OSS，避免依赖固定路径（如 /favicon.ico）导致图标无法显示
 *
 * @author RawChen
 */
public interface FaviconService {

    /**
     * 解析站点图标并转存到OSS
     *
     * @param siteUrl 站点地址（首页或订阅地址均可）
     * @return OSS访问地址；解析或存储失败时返回null
     */
    String resolveAndStore(String siteUrl);

    /**
     * 仅解析站点图标地址，不做存储
     *
     * @param siteUrl 站点地址（首页或订阅地址均可）
     * @return 图标绝对地址；解析失败时返回null
     */
    String resolveIconUrl(String siteUrl);
}
