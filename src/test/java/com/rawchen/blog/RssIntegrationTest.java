package com.rawchen.blog;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.rawchen.blog.entity.Moment;
import com.rawchen.blog.entity.RssFeed;
import com.rawchen.blog.entity.RssItem;
import com.rawchen.blog.mapper.MomentMapper;
import com.rawchen.blog.mapper.RssFeedMapper;
import com.rawchen.blog.mapper.RssItemMapper;
import com.rawchen.blog.service.RssFeedService;
import com.rawchen.blog.service.RssFetchService;
import com.rawchen.blog.util.RssUtils;
import com.rawchen.blog.vo.RssFetchResultVO;
import com.rawchen.blog.vo.RssImportResultVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RSS 自研模块集成验证
 * <p>
 * 覆盖：真实订阅源抓取 → 去重 → 入库 → 朋友圈重建 → OPML 导入解析。
 * 注意：本测试会重写 blog_moment 表，跑完需用备份恢复。
 * <p>
 * 由于会连接真实数据库并抓取真实网络，默认不执行，需显式开启：
 * <pre>mvn test -Drss.it=true -Dtest=RssIntegrationTest</pre>
 *
 * @author RawChen
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.quartz.auto-startup=false",
        "logging.level.com.rawchen.blog.mapper=info"
})
@EnabledIfSystemProperty(named = "rss.it", matches = "true")
@DisplayName("RSS聚合入库链路验证")
class RssIntegrationTest {

    /**
     * 真实可访问的订阅源
     */
    private static final String TEST_FEED_URL = "https://www.ruanyifeng.com/blog/atom.xml";

    /**
     * 测试涉及的订阅地址，清理时按 URL 精确匹配
     */
    private static final String[] TEST_FEED_URLS = {
            "https://www.ruanyifeng.com/blog/atom.xml",
            "https://www.ixbt.com/export/news.rss",
            "https://sspai.com/feed"
    };

    /**
     * 测试订阅源分组，便于清理
     */
    private static final String TEST_CATEGORY = "RSS链路验证";

    @Autowired
    private RssFeedMapper rssFeedMapper;

    @Autowired
    private RssItemMapper rssItemMapper;

    @Autowired
    private MomentMapper momentMapper;

    @Autowired
    private RssFetchService rssFetchService;

    @Autowired
    private RssFeedService rssFeedService;

    @AfterEach
    void cleanup() {
        // 按 URL 精确清理：覆盖测试直连源与 OPML 导入的源（含无分组的顶层源）
        List<RssFeed> feeds = rssFeedMapper.selectList(
                new LambdaQueryWrapper<RssFeed>().in(RssFeed::getUrl, TEST_FEED_URLS));
        for (RssFeed feed : feeds) {
            rssItemMapper.physicalDeleteByFeedId(feed.getId());
            rssFeedMapper.physicalDeleteById(feed.getId());
        }
    }

    @Test
    @DisplayName("真实订阅源抓取并入库，去重与元信息补全生效")
    void testFetchRealFeed() {
        // 准备订阅源
        RssFeed feed = new RssFeed();
        feed.setUrl(TEST_FEED_URL);
        feed.setUrlHash(RssUtils.md5(TEST_FEED_URL));
        feed.setTitle("");
        feed.setCategory(TEST_CATEGORY);
        feed.setStatus(1);
        feed.setFetchInterval(30);
        feed.setErrorCount(0);
        rssFeedMapper.insert(feed);
        Long feedId = feed.getId();
        assertNotNull(feedId);

        // 第一次抓取
        RssFetchResultVO first = rssFetchService.fetchFeed(feedId, 20);
        System.out.println("[首次抓取] " + first.getMessage());
        assertTrue(first.getSuccessCount() > 0, "首次抓取应成功: " + first.getMessage());

        // 条目入库校验
        List<RssItem> items = rssItemMapper.selectList(
                new LambdaQueryWrapper<RssItem>().eq(RssItem::getFeedId, feedId));
        assertFalse(items.isEmpty(), "抓取后应有条目入库");
        for (RssItem item : items) {
            assertNotNull(item.getTitle());
            assertFalse(item.getTitle().trim().isEmpty(), "条目标题不能为空");
            assertNotNull(item.getGuidHash());
            assertEquals(32, item.getGuidHash().length(), "guid_hash 应为 md5 长度");
            assertNotNull(item.getContent(), "条目正文不应为空");
        }

        // guid_hash 唯一性
        long distinctHash = items.stream().map(RssItem::getGuidHash).distinct().count();
        assertEquals(items.size(), distinctHash, "guid_hash 不应重复");

        // 订阅源元信息自动补全
        RssFeed updated = rssFeedMapper.selectById(feedId);
        assertNotNull(updated.getTitle());
        assertFalse(updated.getTitle().trim().isEmpty(), "订阅源标题应自动补全");
        assertEquals(1, updated.getLastFetchStatus(), "抓取状态应为成功");

        // 第二次抓取：去重生效，不应重复插入
        RssFetchResultVO second = rssFetchService.fetchFeed(feedId, 20);
        System.out.println("[二次抓取] " + second.getMessage());
        List<RssItem> itemsAfter = rssItemMapper.selectList(
                new LambdaQueryWrapper<RssItem>().eq(RssItem::getFeedId, feedId));
        assertEquals(items.size(), itemsAfter.size(), "重复抓取不应新增重复条目");
    }

    @Test
    @DisplayName("重建朋友圈：条目写入 blog_moment")
    void testRebuildMoments() {
        // 依赖上一个测试写入的条目；若不存在则先抓一次
        Long count = rssItemMapper.selectCount(null);
        if (count == null || count == 0) {
            RssFeed feed = new RssFeed();
            feed.setUrl(TEST_FEED_URL);
            feed.setUrlHash(RssUtils.md5(TEST_FEED_URL));
            feed.setCategory(TEST_CATEGORY);
            feed.setStatus(1);
            feed.setFetchInterval(30);
            feed.setErrorCount(0);
            rssFeedMapper.insert(feed);
            rssFetchService.fetchFeed(feed.getId(), 20);
        }

        int momentCount = rssFetchService.rebuildMoments(1000);
        System.out.println("[重建朋友圈] 写入条数 = " + momentCount);
        assertTrue(momentCount > 0, "朋友圈应写入数据");

        List<Moment> moments = momentMapper.selectList(
                new LambdaQueryWrapper<Moment>().orderByDesc(Moment::getPublishTime).last("LIMIT 5"));
        assertFalse(moments.isEmpty(), "blog_moment 应有数据");
        for (Moment moment : moments) {
            assertNotNull(moment.getTitle());
            assertNotNull(moment.getPublishTime());
        }
        System.out.println("[朋友圈样例] " + moments.get(0).getTitle());
    }

    @Test
    @DisplayName("OPML导入：解析分组与订阅源")
    void testImportOpml() {
        String opml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<opml version=\"1.0\">\n"
                + "  <head><title>测试订阅</title></head>\n"
                + "  <body>\n"
                + "    <outline text=\"技术\">\n"
                + "      <outline text=\"阮一峰\" type=\"rss\" xmlUrl=\"https://www.ruanyifeng.com/blog/atom.xml\" htmlUrl=\"https://www.ruanyifeng.com/blog/\"/>\n"
                + "      <outline text=\"酷壳\" type=\"rss\" xmlUrl=\"https://www.ixbt.com/export/news.rss\" htmlUrl=\"https://www.ixbt.com/\"/>\n"
                + "    </outline>\n"
                + "    <outline text=\"资讯\" type=\"rss\" xmlUrl=\"https://sspai.com/feed\" htmlUrl=\"https://sspai.com\"/>\n"
                + "  </body>\n"
                + "</opml>";

        RssImportResultVO result = rssFeedService.importOpml(opml);
        System.out.println("[OPML导入] " + result.getMessage());
        assertEquals(3, result.getTotal(), "应解析出3个订阅源");
        assertTrue(result.getAdded() >= 1, "应至少新增1个订阅源");

        // 分组应保留
        List<String> categories = rssFeedService.listCategories();
        assertTrue(categories.contains("技术"), "应保留分组「技术」: " + categories);

        // 导入的源由 @AfterEach 按 URL 统一清理
    }
}
