package com.rawchen.blog.service;

import com.rawchen.blog.vo.RssFetchResultVO;

/**
 * RSS抓取服务
 *
 * @author RawChen
 */
public interface RssFetchService {

    /**
     * 抓取全部启用的订阅源
     *
     * @param maxItems     单个订阅源单次最多处理的条目数
     * @param concurrency  同时抓取的订阅源数量
     * @param momentLimit  同步到朋友圈的条目数量
     * @return 抓取结果
     */
    RssFetchResultVO fetchAll(int maxItems, int concurrency, int momentLimit);

    /**
     * 抓取指定订阅源
     *
     * @param feedId   订阅源ID
     * @param maxItems 单次最多处理的条目数
     * @return 抓取结果
     */
    RssFetchResultVO fetchFeed(Long feedId, int maxItems);

    /**
     * 从本地RSS条目重建朋友圈数据
     *
     * @param momentLimit 保留条目数量
     * @return 朋友圈条目数
     */
    int rebuildMoments(int momentLimit);
}
