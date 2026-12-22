package com.rawchen.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.rawchen.blog.entity.Moment;
import com.rawchen.blog.entity.RssFeed;
import com.rawchen.blog.entity.RssItem;
import com.rawchen.blog.mapper.RssFeedMapper;
import com.rawchen.blog.mapper.RssItemMapper;
import com.rawchen.blog.service.FaviconService;
import com.rawchen.blog.service.MomentService;
import com.rawchen.blog.service.RssFetchService;
import com.rawchen.blog.service.RssItemService;
import com.rawchen.blog.util.RssUtils;
import com.rawchen.blog.vo.RssFetchResultVO;
import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.ResourceAccessException;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * RSS抓取服务实现
 * <p>
 * 内存控制要点：
 * 1. 条件请求(ETag/Last-Modified)命中304直接跳过解析；
 * 2. 单个订阅源单次最多处理 maxItems 条，限制Rome构建DOM的峰值；
 * 3. 入库分批(BATCH_SIZE)，避免条目正文同时驻留内存；
 * 4. 重建朋友圈时显式裁剪字段，不查询 content 正文列。
 *
 * @author RawChen
 */
@Slf4j
@Service
public class RssFetchServiceImpl implements RssFetchService {

    /**
     * 单个订阅源单次最多处理的条目数
     */
    private static final int DEFAULT_MAX_ITEMS = 50;

    /**
     * 单个订阅源单次最多处理的条目数上限
     */
    private static final int MAX_ITEMS_LIMIT = 500;

    /**
     * 入库批大小
     */
    private static final int BATCH_SIZE = 20;

    /**
     * 同时抓取的订阅源数量
     */
    private static final int DEFAULT_CONCURRENCY = 3;

    /**
     * 同时抓取的订阅源数量上限
     */
    private static final int MAX_CONCURRENCY = 10;

    /**
     * 每个订阅源保留的最大条目数
     */
    private static final int KEEP_ITEMS_PER_FEED = 200;

    /**
     * 连续失败达到该次数自动停用订阅源
     */
    private static final int AUTO_DISABLE_ERROR_COUNT = 5;

    /**
     * 朋友圈摘要长度
     */
    private static final int SUMMARY_LENGTH = 99;

    @Autowired
    private RssFeedMapper rssFeedMapper;

    @Autowired
    private RssItemMapper rssItemMapper;

    @Autowired
    private RssItemService rssItemService;

    @Autowired
    private MomentService momentService;

    @Autowired
    private FaviconService faviconService;

    @Autowired
    private RestTemplate restTemplate;

    @Override
    public RssFetchResultVO fetchAll(int maxItems, int concurrency, int momentLimit) {
        long start = System.currentTimeMillis();

        int limit = clamp(maxItems <= 0 ? DEFAULT_MAX_ITEMS : maxItems, 1, MAX_ITEMS_LIMIT);
        int poolSize = clamp(concurrency <= 0 ? DEFAULT_CONCURRENCY : concurrency, 1, MAX_CONCURRENCY);

        RssFetchResultVO result = new RssFetchResultVO();

        // 优先抓取最久未抓取的订阅源（last_fetch_time 为NULL的排在最前）
        List<RssFeed> feeds = rssFeedMapper.selectList(new LambdaQueryWrapper<RssFeed>()
                .eq(RssFeed::getStatus, 1)
                .orderByAsc(RssFeed::getLastFetchTime));

        result.setFeedCount(feeds.size());

        if (feeds.isEmpty()) {
            result.setMessage("没有启用中的订阅源");
            result.setCost(System.currentTimeMillis() - start);
            return result;
        }

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);
        AtomicInteger skipCount = new AtomicInteger(0);
        AtomicInteger newItemCount = new AtomicInteger(0);
        List<RssFetchResultVO.FeedError> errors = Collections.synchronizedList(new ArrayList<>());

        ExecutorService executor = Executors.newFixedThreadPool(poolSize);
        try {
            List<Future<FeedOutcome>> futures = new ArrayList<>(feeds.size());
            for (RssFeed feed : feeds) {
                futures.add(executor.submit(() -> fetchOne(feed, limit)));
            }
            for (Future<FeedOutcome> future : futures) {
                try {
                    FeedOutcome outcome = future.get(120, TimeUnit.SECONDS);
                    if (outcome.isNotModified()) {
                        skipCount.incrementAndGet();
                    }
                    if (outcome.isSuccess()) {
                        successCount.incrementAndGet();
                    } else {
                        failCount.incrementAndGet();
                        errors.add(new RssFetchResultVO.FeedError(
                                outcome.getFeedTitle(), outcome.getFeedUrl(), outcome.getMessage()));
                    }
                    newItemCount.addAndGet(outcome.getNewItemCount());
                } catch (Exception e) {
                    failCount.incrementAndGet();
                    log.warn("订阅源抓取任务异常: {}", e.getMessage());
                }
            }
        } finally {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                executor.shutdownNow();
            }
        }

        // 同步到朋友圈
        int momentCount = 0;
        try {
            momentCount = rebuildMoments(momentLimit <= 0 ? 1000 : momentLimit);
        } catch (Exception e) {
            log.error("同步朋友圈数据失败", e);
        }

        result.setSuccessCount(successCount.get());
        result.setFailCount(failCount.get());
        result.setSkipCount(skipCount.get());
        result.setNewItemCount(newItemCount.get());
        result.setMomentCount(momentCount);
        result.setErrors(errors);
        result.setCost(System.currentTimeMillis() - start);

        Long total = rssItemMapper.selectCount(null);
        result.setTotalItemCount(total == null ? 0 : total.intValue());

        result.setMessage(String.format("抓取完成: 源%d个, 成功%d, 失败%d, 未变化%d, 新增%d条, 朋友圈%d条, 耗时%dms",
                result.getFeedCount(), result.getSuccessCount(), result.getFailCount(),
                result.getSkipCount(), result.getNewItemCount(), result.getMomentCount(), result.getCost()));
        log.info(result.getMessage());

        return result;
    }

    @Override
    public RssFetchResultVO fetchFeed(Long feedId, int maxItems) {
        RssFetchResultVO result = new RssFetchResultVO();

        RssFeed feed = rssFeedMapper.selectById(feedId);
        if (feed == null) {
            result.setMessage("订阅源不存在");
            return result;
        }

        int limit = clamp(maxItems <= 0 ? DEFAULT_MAX_ITEMS : maxItems, 1, MAX_ITEMS_LIMIT);
        FeedOutcome outcome = fetchOne(feed, limit);

        result.setFeedCount(1);
        if (outcome.isSuccess()) {
            result.setSuccessCount(1);
            if (outcome.isNotModified()) {
                result.setSkipCount(1);
            }
        } else {
            result.setFailCount(1);
            result.setErrors(Collections.singletonList(
                    new RssFetchResultVO.FeedError(feed.getTitle(), feed.getUrl(), outcome.getMessage())));
        }
        result.setNewItemCount(outcome.getNewItemCount());
        result.setMessage(outcome.isSuccess()
                ? String.format("抓取成功: %s, 新增%d条", feed.getTitle(), outcome.getNewItemCount())
                : String.format("抓取失败: %s - %s", feed.getTitle(), outcome.getMessage()));
        return result;
    }

    @Override
    public int rebuildMoments(int momentLimit) {
        int limit = clamp(momentLimit <= 0 ? 1000 : momentLimit, 1, 5000);

        // 显式裁剪字段：不查询 content 正文列，1000条正文约占用20MB内存
        List<RssItem> items = rssItemMapper.selectRecentForMoments(limit);
        if (items.isEmpty()) {
            momentService.replaceAll(new ArrayList<>());
            return 0;
        }

        // 批量加载订阅源信息（用于站点名与图标）
        Set<Long> feedIds = items.stream().map(RssItem::getFeedId).collect(Collectors.toSet());
        Map<Long, RssFeed> feedMap = rssFeedMapper.selectBatchIds(feedIds).stream()
                .collect(Collectors.toMap(RssFeed::getId, f -> f));

        List<Moment> moments = new ArrayList<>(items.size());
        for (RssItem item : items) {
            RssFeed feed = feedMap.get(item.getFeedId());
            Moment moment = new Moment();
            moment.setTitle(RssUtils.truncate(item.getTitle(), 255));
            moment.setLink(item.getLink());
            moment.setDescription(RssUtils.truncate(item.getSummary(), SUMMARY_LENGTH));
            moment.setAuthor(item.getAuthor());
            moment.setSiteName(item.getSiteName() != null ? item.getSiteName()
                    : (feed != null ? feed.getTitle() : null));
            moment.setIcon(feed != null ? feed.getIcon() : null);
            moment.setImg(item.getImg());
            moment.setPublishTime(item.getPublishedTime() != null ? item.getPublishedTime() : item.getCreateTime());
            moments.add(moment);
        }

        momentService.replaceAll(moments);
        return moments.size();
    }

    // ==================================================================
    // 内部方法
    // ==================================================================

    /**
     * 抓取单个订阅源
     */
    private FeedOutcome fetchOne(RssFeed feed, int maxItems) {
        FeedOutcome outcome = new FeedOutcome();
        outcome.setFeedTitle(feed.getTitle());
        outcome.setFeedUrl(feed.getUrl());

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("Accept",
                    "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.9, */*;q=0.8");
            headers.set("Cache-Control", "no-cache");
            if (feed.getEtag() != null && !feed.getEtag().isEmpty()) {
                headers.setIfNoneMatch(feed.getEtag());
            }
            if (feed.getLastModified() != null && !feed.getLastModified().isEmpty()) {
                // 直接写入原始HTTP日期字符串，避免时区/格式转换
                headers.set(HttpHeaders.IF_MODIFIED_SINCE, feed.getLastModified());
            }

            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<byte[]> response = restTemplate.exchange(
                    feed.getUrl(), HttpMethod.GET, entity, byte[].class);

            HttpHeaders respHeaders = response.getHeaders();
            String etag = respHeaders.getFirst(HttpHeaders.ETAG);
            String lastModified = respHeaders.getFirst(HttpHeaders.LAST_MODIFIED);

            if (response.getStatusCode() == HttpStatus.NOT_MODIFIED) {
                outcome.setNotModified(true);
                outcome.setSuccess(true);
                updateFeedStatus(feed, etag, lastModified, true, "内容未变化");
                return outcome;
            }

            byte[] body = response.getBody();
            if (body == null || body.length == 0) {
                outcome.setSuccess(false);
                outcome.setMessage("响应内容为空");
                updateFeedStatus(feed, etag, lastModified, false, "响应内容为空");
                return outcome;
            }

            SyndFeed syndFeed = parseFeed(body);
            if (syndFeed == null) {
                outcome.setSuccess(false);
                outcome.setMessage("订阅内容解析失败");
                updateFeedStatus(feed, etag, lastModified, false, "订阅内容解析失败");
                return outcome;
            }

            int newCount = saveEntries(feed, syndFeed, maxItems);

            // 首次抓取或标题为空时，用feed自身信息补全
            if (feed.getTitle() == null || feed.getTitle().isEmpty()) {
                feed.setTitle(RssUtils.truncate(syndFeed.getTitle(), 255));
            }
            if (feed.getSiteUrl() == null || feed.getSiteUrl().isEmpty()) {
                feed.setSiteUrl(syndFeed.getLink());
            }
            if (feed.getIcon() == null || feed.getIcon().isEmpty()) {
                feed.setIcon(resolveIcon(syndFeed, feed));
            }
            if (feed.getDescription() == null || feed.getDescription().isEmpty()) {
                feed.setDescription(RssUtils.truncate(RssUtils.stripHtml(syndFeed.getDescription()), 1000));
            }

            outcome.setSuccess(true);
            outcome.setNewItemCount(newCount);
            updateFeedStatus(feed, etag, lastModified, true, "抓取成功，新增" + newCount + "条");
            return outcome;

        } catch (HttpStatusCodeException e) {
            outcome.setSuccess(false);
            outcome.setMessage("HTTP " + e.getRawStatusCode());
            updateFeedStatus(feed, null, null, false, "HTTP " + e.getRawStatusCode());
            return outcome;
        } catch (ResourceAccessException e) {
            outcome.setSuccess(false);
            outcome.setMessage("网络异常或超时");
            updateFeedStatus(feed, null, null, false, "网络异常或超时");
            return outcome;
        } catch (Exception e) {
            log.warn("抓取订阅源[{}]异常: {}", feed.getUrl(), e.getMessage());
            outcome.setSuccess(false);
            outcome.setMessage(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            updateFeedStatus(feed, null, null, false, outcome.getMessage());
            return outcome;
        }
    }

    /**
     * 解析订阅内容，失败或乱码时尝试常见中文编码兜底
     */
    private SyndFeed parseFeed(byte[] body) {
        try {
            SyndFeed feed = new SyndFeedInput().build(new XmlReader(new ByteArrayInputStream(body)));
            if (feed != null && !RssUtils.looksGarbled(feed.getTitle())) {
                return feed;
            }
            SyndFeed fallback = parseWithCharsetFallback(body);
            return fallback != null ? fallback : feed;
        } catch (Exception e) {
            log.debug("默认编码解析失败，尝试中文编码兜底: {}", e.getMessage());
            SyndFeed fallback = parseWithCharsetFallback(body);
            if (fallback != null) {
                return fallback;
            }
            throw new IllegalArgumentException("订阅内容解析失败: " + e.getMessage());
        }
    }

    /**
     * 中文编码兜底解析
     */
    private SyndFeed parseWithCharsetFallback(byte[] body) {
        String[] candidates = {"GBK", "GB18030", "Big5"};
        for (String charset : candidates) {
            try {
                byte[] utf8 = RssUtils.toUtf8Bytes(body, charset);
                SyndFeed feed = new SyndFeedInput().build(new XmlReader(new ByteArrayInputStream(utf8)));
                if (feed != null && feed.getEntries() != null && !feed.getEntries().isEmpty()
                        && !RssUtils.looksGarbled(feed.getTitle())) {
                    return feed;
                }
            } catch (Exception ignore) {
                // 尝试下一个编码
            }
        }
        return null;
    }

    /**
     * 保存条目（去重后分批入库）
     */
    private int saveEntries(RssFeed feed, SyndFeed syndFeed, int maxItems) {
        List<SyndEntry> entries = syndFeed.getEntries();
        if (entries == null || entries.isEmpty()) {
            return 0;
        }

        // 限制单次处理条数，控制内存峰值
        List<SyndEntry> limited = entries.size() > maxItems
                ? entries.subList(0, maxItems) : entries;

        String feedTitle = feed.getTitle() != null ? feed.getTitle() : syndFeed.getTitle();
        String siteName = syndFeed.getTitle() != null ? syndFeed.getTitle() : feedTitle;

        List<RssItem> candidates = new ArrayList<>(limited.size());
        for (SyndEntry entry : limited) {
            RssItem item = convertEntry(feed.getId(), entry, siteName);
            if (item != null) {
                candidates.add(item);
            }
        }
        if (candidates.isEmpty()) {
            return 0;
        }

        // 批量查询已存在的条目，避免逐条查询（只取 guid_hash 字段，不带正文）
        List<String> hashes = candidates.stream().map(RssItem::getGuidHash).collect(Collectors.toList());
        Set<String> existing = rssItemMapper.selectList(new LambdaQueryWrapper<RssItem>()
                        .select(RssItem::getGuidHash)
                        .eq(RssItem::getFeedId, feed.getId())
                        .in(RssItem::getGuidHash, hashes))
                .stream().map(RssItem::getGuidHash).collect(Collectors.toSet());

        List<RssItem> toInsert = candidates.stream()
                .filter(item -> !existing.contains(item.getGuidHash()))
                .collect(Collectors.toList());

        int inserted = 0;
        for (int i = 0; i < toInsert.size(); i += BATCH_SIZE) {
            List<RssItem> batch = toInsert.subList(i, Math.min(i + BATCH_SIZE, toInsert.size()));
            rssItemService.saveBatch(batch, BATCH_SIZE);
            inserted += batch.size();
        }

        // 清理历史条目，控制表体积
        cleanOldItems(feed.getId());
        return inserted;
    }

    /**
     * 单个条目转换
     */
    private RssItem convertEntry(Long feedId, SyndEntry entry, String siteName) {
        try {
            String title = entry.getTitle();
            if (title == null || title.trim().isEmpty()) {
                return null;
            }

            String link = entry.getLink();
            String guid = entry.getUri();
            if (guid == null || guid.trim().isEmpty()) {
                guid = link;
            }
            if (guid == null || guid.trim().isEmpty()) {
                guid = title;
            }

            LocalDateTime published = null;
            Date date = entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate();
            if (date != null) {
                published = LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
            }

            // 正文：优先 content，其次 description
            String html = null;
            List<SyndContent> contents = entry.getContents();
            if (contents != null && !contents.isEmpty() && contents.get(0).getValue() != null) {
                html = contents.get(0).getValue();
            } else if (entry.getDescription() != null) {
                html = entry.getDescription().getValue();
            }
            if (html == null) {
                html = "";
            }

            RssItem item = new RssItem();
            item.setFeedId(feedId);
            item.setGuid(RssUtils.truncate(guid, 500));
            item.setGuidHash(RssUtils.md5(feedId + "|" + guid));
            item.setTitle(RssUtils.truncate(title.trim(), 500));
            item.setLink(link);
            item.setAuthor(entry.getAuthor());
            item.setSiteName(RssUtils.truncate(siteName, 250));
            item.setSummary(RssUtils.truncate(RssUtils.stripHtml(html), 1000));
            item.setImg(RssUtils.extractFirstImage(html));
            item.setContent(html);
            item.setPublishedTime(published);
            return item;
        } catch (Exception e) {
            log.warn("条目转换失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 清理订阅源的历史条目，只保留最近 KEEP_ITEMS_PER_FEED 条
     * <p>
     * 使用自定义物理删除SQL：逻辑删除会占用 guid_hash 唯一索引，导致后续插入冲突
     */
    private void cleanOldItems(Long feedId) {
        try {
            rssItemMapper.deleteOldItems(feedId, KEEP_ITEMS_PER_FEED);
        } catch (Exception e) {
            log.warn("清理历史条目失败: {}", e.getMessage());
        }
    }

    /**
     * 解析站点图标
     * <p>
     * 优先抓取站点首页HTML解析&lt;link rel="icon"&gt;声明并转存OSS，
     * 拿不到时回退到RSS自带的图片地址；不再拼接固定路径 /favicon.ico
     *
     * @return 图标绝对地址（OSS地址），解析失败时返回null
     */
    private String resolveIcon(SyndFeed syndFeed, RssFeed feed) {
        String siteUrl = syndFeed.getLink();
        if (siteUrl == null || siteUrl.trim().isEmpty()) {
            siteUrl = feed.getSiteUrl();
        }
        if (siteUrl != null && !siteUrl.trim().isEmpty()) {
            try {
                String icon = faviconService.resolveAndStore(siteUrl);
                if (icon != null && !icon.isEmpty()) {
                    return icon;
                }
            } catch (Exception e) {
                log.warn("解析站点图标失败[{}]: {}", siteUrl, e.getMessage());
            }
        }
        try {
            if (syndFeed.getImage() != null && syndFeed.getImage().getUrl() != null) {
                return syndFeed.getImage().getUrl();
            }
        } catch (Exception ignore) {
            // 忽略
        }
        return null;
    }

    /**
     * 更新订阅源抓取状态
     * <p>
     * 使用 UpdateWrapper 精确控制字段写入：响应未携带 ETag/Last-Modified 时需要清空旧值，
     * 否则下次带上过期的 If-None-Match 会导致错误的 304
     */
    private void updateFeedStatus(RssFeed feed, String etag, String lastModified,
                                  boolean success, String message) {
        try {
            LambdaUpdateWrapper<RssFeed> wrapper = new LambdaUpdateWrapper<>();
            wrapper.eq(RssFeed::getId, feed.getId());
            wrapper.set(RssFeed::getEtag, etag);
            wrapper.set(RssFeed::getLastModified, lastModified);
            wrapper.set(RssFeed::getLastFetchTime, LocalDateTime.now());
            wrapper.set(RssFeed::getLastFetchStatus, success ? 1 : 0);
            wrapper.set(RssFeed::getUpdateTime, LocalDateTime.now());

            if (success) {
                wrapper.set(RssFeed::getErrorCount, 0);
                wrapper.set(RssFeed::getLastFetchMessage, RssUtils.truncate(message, 500));
            } else {
                int errorCount = (feed.getErrorCount() == null ? 0 : feed.getErrorCount()) + 1;
                wrapper.set(RssFeed::getErrorCount, errorCount);
                if (errorCount >= AUTO_DISABLE_ERROR_COUNT) {
                    wrapper.set(RssFeed::getStatus, 0);
                    wrapper.set(RssFeed::getLastFetchMessage, RssUtils.truncate(
                            message + "，连续失败" + errorCount + "次已自动停用", 500));
                    log.warn("订阅源[{}]连续失败{}次，已自动停用", feed.getUrl(), errorCount);
                } else {
                    wrapper.set(RssFeed::getLastFetchMessage, RssUtils.truncate(message, 500));
                }
            }

            // 补全订阅源元信息（首次抓取时）
            if (feed.getTitle() != null && !feed.getTitle().isEmpty()) {
                wrapper.set(RssFeed::getTitle, feed.getTitle());
            }
            if (feed.getSiteUrl() != null && !feed.getSiteUrl().isEmpty()) {
                wrapper.set(RssFeed::getSiteUrl, feed.getSiteUrl());
            }
            if (feed.getIcon() != null && !feed.getIcon().isEmpty()) {
                wrapper.set(RssFeed::getIcon, feed.getIcon());
            }
            if (feed.getDescription() != null && !feed.getDescription().isEmpty()) {
                wrapper.set(RssFeed::getDescription, feed.getDescription());
            }

            rssFeedMapper.update(null, wrapper);
        } catch (Exception e) {
            log.warn("更新订阅源状态失败: {}", e.getMessage());
        }
    }

    private int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * 单个订阅源抓取结果
     */
    private static class FeedOutcome {

        private boolean success;
        private boolean notModified;
        private int newItemCount;
        private String feedTitle;
        private String feedUrl;
        private String message;

        boolean isSuccess() {
            return success;
        }

        void setSuccess(boolean success) {
            this.success = success;
        }

        boolean isNotModified() {
            return notModified;
        }

        void setNotModified(boolean notModified) {
            this.notModified = notModified;
        }

        int getNewItemCount() {
            return newItemCount;
        }

        void setNewItemCount(int newItemCount) {
            this.newItemCount = newItemCount;
        }

        String getFeedTitle() {
            return feedTitle;
        }

        void setFeedTitle(String feedTitle) {
            this.feedTitle = feedTitle;
        }

        String getFeedUrl() {
            return feedUrl;
        }

        void setFeedUrl(String feedUrl) {
            this.feedUrl = feedUrl;
        }

        String getMessage() {
            return message;
        }

        void setMessage(String message) {
            this.message = message;
        }
    }
}
