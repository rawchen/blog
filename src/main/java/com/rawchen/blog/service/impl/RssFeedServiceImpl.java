package com.rawchen.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.rawchen.blog.common.PageResult;
import com.rawchen.blog.dto.RssFeedDTO;
import com.rawchen.blog.entity.Moment;
import com.rawchen.blog.entity.RssFeed;
import com.rawchen.blog.entity.RssItem;
import com.rawchen.blog.exception.BusinessException;
import com.rawchen.blog.mapper.RssFeedMapper;
import com.rawchen.blog.mapper.RssItemMapper;
import com.rawchen.blog.service.RssFeedService;
import com.rawchen.blog.service.RssFetchService;
import com.rawchen.blog.service.FaviconService;
import com.rawchen.blog.util.OpmlImporter;
import com.rawchen.blog.util.RssUtils;
import com.rawchen.blog.util.UrlUtils;
import com.rawchen.blog.vo.RssFeedVO;
import com.rawchen.blog.vo.RssFeedCountVO;
import com.rawchen.blog.vo.RssImportResultVO;
import com.rawchen.blog.vo.RssItemVO;
import com.rawchen.blog.vo.RssStatVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * RSS订阅源服务实现
 *
 * @author RawChen
 */
@Slf4j
@Service
public class RssFeedServiceImpl implements RssFeedService {

    @Autowired
    private RssFeedMapper rssFeedMapper;

    @Autowired
    private RssItemMapper rssItemMapper;

    @Autowired
    private RssFetchService rssFetchService;

    @Autowired
    private FaviconService faviconService;

    @Autowired
    @Qualifier("taskJobExecutor")
    private ThreadPoolExecutor taskJobExecutor;

    @Override
    public PageResult<RssFeedVO> pageFeed(long current, long size, String keyword, Integer status) {
        long pageSize = Math.min(Math.max(size, 1), 100);

        LambdaQueryWrapper<RssFeed> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.trim().isEmpty()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(RssFeed::getTitle, kw).or().like(RssFeed::getUrl, kw));
        }
        if (status != null) {
            wrapper.eq(RssFeed::getStatus, status);
        }
        wrapper.orderByDesc(RssFeed::getCreateTime);

        Page<RssFeed> page = rssFeedMapper.selectPage(new Page<>(current, pageSize), wrapper);

        // 统计各订阅源条目数
        Map<Long, Long> countMap = loadItemCounts();

        List<RssFeedVO> records = new ArrayList<>();
        for (RssFeed feed : page.getRecords()) {
            RssFeedVO vo = RssFeedVO.from(feed);
            vo.setItemCount(countMap.getOrDefault(feed.getId(), 0L));
            records.add(vo);
        }
        return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), page.getPages(), records);
    }

    @Override
    public RssFeedVO getFeed(Long id) {
        RssFeed feed = rssFeedMapper.selectById(id);
        if (feed == null) {
            throw new BusinessException("订阅源不存在");
        }
        RssFeedVO vo = RssFeedVO.from(feed);
        vo.setItemCount(rssItemMapper.selectCount(
                new LambdaQueryWrapper<RssItem>().eq(RssItem::getFeedId, id)));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RssFeedVO saveFeed(RssFeedDTO dto) {
        String url = normalizeUrl(dto.getUrl());
        String urlHash = RssUtils.md5(url);

        if (dto.getId() == null) {
            // 新增
            Long existed = rssFeedMapper.selectCount(
                    new LambdaQueryWrapper<RssFeed>().eq(RssFeed::getUrlHash, urlHash));
            if (existed != null && existed > 0) {
                throw new BusinessException("该订阅地址已存在");
            }

            RssFeed feed = new RssFeed();
            fillFeed(feed, dto, url, urlHash);
            rssFeedMapper.insert(feed);

            // 新增时自动解析站点图标：抓取站点首页HTML解析<link rel="icon">并转存OSS
            resolveAndSaveIcon(feed);

            // 异步抓取一次，自动补全标题/图标等信息
            triggerFetch(feed.getId());
            return RssFeedVO.from(feed);
        }

        // 更新
        RssFeed exist = rssFeedMapper.selectById(dto.getId());
        if (exist == null) {
            throw new BusinessException("订阅源不存在");
        }

        LambdaUpdateWrapper<RssFeed> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(RssFeed::getId, dto.getId());
        wrapper.set(RssFeed::getUrl, url);
        wrapper.set(RssFeed::getUrlHash, urlHash);
        if (dto.getTitle() != null && !dto.getTitle().trim().isEmpty()) {
            wrapper.set(RssFeed::getTitle, dto.getTitle().trim());
        }
        if (dto.getSiteUrl() != null) {
            wrapper.set(RssFeed::getSiteUrl, dto.getSiteUrl());
        }
        if (dto.getIcon() != null) {
            wrapper.set(RssFeed::getIcon, dto.getIcon());
        }
        if (dto.getDescription() != null) {
            wrapper.set(RssFeed::getDescription, dto.getDescription());
        }
        if (dto.getCategory() != null && !dto.getCategory().trim().isEmpty()) {
            wrapper.set(RssFeed::getCategory, dto.getCategory().trim());
        }
        if (dto.getStatus() != null) {
            wrapper.set(RssFeed::getStatus, dto.getStatus());
        }
        if (dto.getFetchInterval() != null) {
            wrapper.set(RssFeed::getFetchInterval, dto.getFetchInterval());
        }
        wrapper.set(RssFeed::getUpdateTime, LocalDateTime.now());
        rssFeedMapper.update(null, wrapper);

        return RssFeedVO.from(rssFeedMapper.selectById(dto.getId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createFeedIfAbsent(RssFeedDTO dto) {
        String url = normalizeUrl(dto.getUrl());
        String urlHash = RssUtils.md5(url);

        // 忽略逻辑删除查询，避免唯一索引冲突
        Long existedId = rssFeedMapper.selectIdByUrlHash(urlHash);
        if (existedId != null) {
            RssFeed existed = rssFeedMapper.selectById(existedId);
            if (existed != null) {
                return existed.getId();
            }
            // 逻辑删除的脏数据：物理清理后重建
            rssFeedMapper.physicalDeleteById(existedId);
            rssItemMapper.physicalDeleteByFeedId(existedId);
        }

        RssFeed feed = new RssFeed();
        fillFeed(feed, dto, url, urlHash);
        rssFeedMapper.insert(feed);

        // 异步抓取一次，自动补全标题/图标等信息
        triggerFetch(feed.getId());
        return feed.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeFeed(Long id) {
        RssFeed feed = rssFeedMapper.selectById(id);
        if (feed == null) {
            throw new BusinessException("订阅源不存在");
        }
        // 物理删除订阅源（逻辑删除会占用 url_hash 唯一索引，导致同一地址无法重新导入）
        rssFeedMapper.physicalDeleteById(id);

        // 同步物理删除条目（逻辑删除会占用 guid_hash 唯一索引）
        rssItemMapper.physicalDeleteByFeedId(id);
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        RssFeed feed = rssFeedMapper.selectById(id);
        if (feed == null) {
            throw new BusinessException("订阅源不存在");
        }
        LambdaUpdateWrapper<RssFeed> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(RssFeed::getId, id);
        wrapper.set(RssFeed::getStatus, status != null ? status : 1);
        // 重新启用时重置失败计数
        if (status != null && status == 1) {
            wrapper.set(RssFeed::getErrorCount, 0);
        }
        wrapper.set(RssFeed::getUpdateTime, LocalDateTime.now());
        rssFeedMapper.update(null, wrapper);
    }

    @Override
    public String refreshIcon(Long id) {
        RssFeed feed = rssFeedMapper.selectById(id);
        if (feed == null) {
            throw new BusinessException("订阅源不存在");
        }
        String siteUrl = resolveSiteUrl(feed);
        if (siteUrl == null) {
            throw new BusinessException("订阅源缺少站点地址，无法解析图标");
        }
        String icon = faviconService.resolveAndStore(siteUrl);
        if (icon == null || icon.isEmpty()) {
            throw new BusinessException("未能解析到站点图标，请确认站点首页可访问");
        }
        updateIcon(feed.getId(), icon);
        return icon;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RssImportResultVO importOpml(String content) {
        RssImportResultVO result = new RssImportResultVO();

        List<OpmlImporter.OpmlEntry> entries = OpmlImporter.parse(content);
        result.setTotal(entries.size());
        if (entries.isEmpty()) {
            result.setMessage("未解析到任何订阅源，请确认OPML文件内容");
            return result;
        }

        int added = 0;
        int skipped = 0;
        for (OpmlImporter.OpmlEntry entry : entries) {
            try {
                String url = normalizeUrl(entry.getUrl());
                String urlHash = RssUtils.md5(url);

                Long existed = rssFeedMapper.selectCount(
                        new LambdaQueryWrapper<RssFeed>().eq(RssFeed::getUrlHash, urlHash));
                if (existed != null && existed > 0) {
                    skipped++;
                    continue;
                }

                RssFeed feed = new RssFeed();
                feed.setUrl(url);
                feed.setUrlHash(urlHash);
                feed.setTitle(entry.getTitle() != null && !entry.getTitle().trim().isEmpty()
                        ? entry.getTitle().trim() : url);
                feed.setSiteUrl(entry.getSiteUrl());
                feed.setCategory(entry.getCategory() != null && !entry.getCategory().trim().isEmpty()
                        ? entry.getCategory().trim() : "默认");
                feed.setStatus(1);
                feed.setFetchInterval(30);
                feed.setErrorCount(0);
                rssFeedMapper.insert(feed);
                added++;
            } catch (Exception e) {
                log.warn("导入订阅源失败[{}]: {}", entry.getUrl(), e.getMessage());
                if (result.getDetails().size() < 20) {
                    result.getDetails().add(entry.getUrl() + " - " + e.getMessage());
                }
            }
        }

        result.setAdded(added);
        result.setSkipped(skipped);
        result.setFailed(result.getTotal() - added - skipped);
        result.setMessage(String.format("导入完成: 共%d个, 新增%d个, 已存在%d个, 失败%d个",
                result.getTotal(), added, skipped, result.getFailed()));
        return result;
    }

    @Override
    public RssStatVO stat() {
        RssStatVO stat = new RssStatVO();

        stat.setFeedCount(rssFeedMapper.selectCount(null));
        stat.setEnabledFeedCount(rssFeedMapper.selectCount(
                new LambdaQueryWrapper<RssFeed>().eq(RssFeed::getStatus, 1)));
        stat.setFailFeedCount(rssFeedMapper.selectCount(
                new LambdaQueryWrapper<RssFeed>().eq(RssFeed::getLastFetchStatus, 0)));
        stat.setItemCount(rssItemMapper.selectCount(null));
        stat.setTodayItemCount(rssItemMapper.selectCount(
                new LambdaQueryWrapper<RssItem>().ge(RssItem::getCreateTime,
                        LocalDateTime.now().toLocalDate().atStartOfDay())));
        stat.setCategoryCount((long) listCategories().size());
        return stat;
    }

    @Override
    public PageResult<RssItemVO> pageItem(long current, long size, Long feedId, String keyword) {
        long pageSize = Math.min(Math.max(size, 1), 100);

        LambdaQueryWrapper<RssItem> wrapper = new LambdaQueryWrapper<>();
        // 显式裁剪字段，不查询 content 正文列
        wrapper.select(RssItem::getId, RssItem::getFeedId, RssItem::getTitle, RssItem::getLink,
                RssItem::getAuthor, RssItem::getSiteName, RssItem::getSummary, RssItem::getImg,
                RssItem::getPublishedTime, RssItem::getCreateTime);
        if (feedId != null) {
            wrapper.eq(RssItem::getFeedId, feedId);
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(RssItem::getTitle, kw).or().like(RssItem::getSummary, kw));
        }
        wrapper.orderByDesc(RssItem::getPublishedTime).orderByDesc(RssItem::getId);

        Page<RssItem> page = rssItemMapper.selectPage(new Page<>(current, pageSize), wrapper);

        // 补充订阅源标题
        List<Long> feedIds = new ArrayList<>();
        for (RssItem item : page.getRecords()) {
            if (item.getFeedId() != null && !feedIds.contains(item.getFeedId())) {
                feedIds.add(item.getFeedId());
            }
        }
        Map<Long, String> feedTitleMap = new HashMap<>();
        if (!feedIds.isEmpty()) {
            for (RssFeed feed : rssFeedMapper.selectBatchIds(feedIds)) {
                feedTitleMap.put(feed.getId(), feed.getTitle());
            }
        }

        List<RssItemVO> records = new ArrayList<>();
        for (RssItem item : page.getRecords()) {
            RssItemVO vo = RssItemVO.from(item);
            vo.setFeedTitle(feedTitleMap.get(item.getFeedId()));
            records.add(vo);
        }
        return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), page.getPages(), records);
    }

    @Override
    public void removeItem(Long id) {
        if (rssItemMapper.selectById(id) == null) {
            throw new BusinessException("条目不存在");
        }
        rssItemMapper.physicalDeleteById(id);
    }

    @Override
    public List<String> listCategories() {
        List<RssFeed> feeds = rssFeedMapper.selectList(
                new LambdaQueryWrapper<RssFeed>().select(RssFeed::getCategory));
        List<String> categories = new ArrayList<>();
        for (RssFeed feed : feeds) {
            if (feed.getCategory() != null && !feed.getCategory().isEmpty()
                    && !categories.contains(feed.getCategory())) {
                categories.add(feed.getCategory());
            }
        }
        return categories;
    }

    @Override
    public void refreshAllAsync() {
        try {
            taskJobExecutor.execute(() -> {
                try {
                    rssFetchService.fetchAll(50, 3, 1000);
                } catch (Exception e) {
                    log.error("异步刷新RSS订阅源失败", e);
                }
            });
        } catch (Exception e) {
            log.error("提交RSS刷新任务失败", e);
            throw new BusinessException("刷新任务提交失败，请稍后重试");
        }
    }

    // ==================================================================
    // 内部方法
    // ==================================================================

    /**
     * 填充订阅源实体公共字段
     */
    private void fillFeed(RssFeed feed, RssFeedDTO dto, String url, String urlHash) {
        feed.setUrl(url);
        feed.setUrlHash(urlHash);
        feed.setTitle(dto.getTitle() != null && !dto.getTitle().trim().isEmpty()
                ? dto.getTitle().trim() : url);
        feed.setSiteUrl(dto.getSiteUrl());
        feed.setIcon(dto.getIcon());
        feed.setDescription(dto.getDescription());
        feed.setCategory(dto.getCategory() != null && !dto.getCategory().trim().isEmpty()
                ? dto.getCategory().trim() : "默认");
        feed.setStatus(dto.getStatus() != null ? dto.getStatus() : 1);
        feed.setFetchInterval(dto.getFetchInterval() != null ? dto.getFetchInterval() : 30);
        feed.setErrorCount(0);
    }

    /**
     * 新增订阅源时解析站点图标
     * <p>
     * 抓取站点首页HTML解析&lt;link rel="icon"&gt;声明并转存OSS，
     * 用户手动填写图标地址时不做处理
     */
    private void resolveAndSaveIcon(RssFeed feed) {
        if (feed.getIcon() != null && !feed.getIcon().trim().isEmpty()) {
            return;
        }
        try {
            String siteUrl = resolveSiteUrl(feed);
            if (siteUrl == null) {
                return;
            }
            String icon = faviconService.resolveAndStore(siteUrl);
            if (icon == null || icon.isEmpty()) {
                log.info("订阅源[{}]未解析到站点图标", feed.getUrl());
                return;
            }
            feed.setIcon(icon);
            updateIcon(feed.getId(), icon);
        } catch (Exception e) {
            log.warn("解析订阅源[{}]站点图标失败: {}", feed.getUrl(), e.getMessage());
        }
    }

    /**
     * 更新订阅源图标
     */
    private void updateIcon(Long feedId, String icon) {
        rssFeedMapper.update(null, new LambdaUpdateWrapper<RssFeed>()
                .eq(RssFeed::getId, feedId)
                .set(RssFeed::getIcon, icon)
                .set(RssFeed::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 获取订阅源站点地址，未填写时从订阅地址推导站点首页
     */
    private String resolveSiteUrl(RssFeed feed) {
        if (feed.getSiteUrl() != null && !feed.getSiteUrl().trim().isEmpty()) {
            return feed.getSiteUrl().trim();
        }
        return UrlUtils.homeUrl(feed.getUrl());
    }

    /**
     * 异步抓取单个订阅源，用于新增后自动补全元信息
     */
    private void triggerFetch(Long feedId) {
        try {
            taskJobExecutor.execute(() -> {
                try {
                    rssFetchService.fetchFeed(feedId, 10);
                } catch (Exception e) {
                    log.warn("自动抓取订阅源[{}]失败: {}", feedId, e.getMessage());
                }
            });
        } catch (Exception e) {
            log.warn("提交抓取任务失败: {}", e.getMessage());
        }
    }

    /**
     * 统计各订阅源条目数
     */
    private Map<Long, Long> loadItemCounts() {
        Map<Long, Long> countMap = new HashMap<>();
        for (RssFeedCountVO vo : rssItemMapper.countGroupByFeed()) {
            countMap.put(vo.getFeedId(), vo.getCnt());
        }
        return countMap;
    }

    /**
     * 规范化订阅地址
     */
    private String normalizeUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new BusinessException("订阅地址不能为空");
        }
        String value = url.trim();
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://" + value;
        }
        if (value.length() > 1024) {
            throw new BusinessException("订阅地址长度不能超过1024");
        }
        return value;
    }
}
