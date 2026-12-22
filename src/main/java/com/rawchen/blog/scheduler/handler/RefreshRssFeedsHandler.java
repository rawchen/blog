package com.rawchen.blog.scheduler.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rawchen.blog.scheduler.HandlerParam;
import com.rawchen.blog.scheduler.JobHandler;
import com.rawchen.blog.service.RssFetchService;
import com.rawchen.blog.vo.RssFetchResultVO;
import lombok.extern.slf4j.Slf4j;
import org.quartz.JobDataMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * RSS订阅源刷新处理器（自研版）
 * <p>
 * 从本地订阅源抓取RSS内容、解析入库，并同步到朋友圈数据。
 * 通过「任务管理」页面配置定时规则即可，无需代码改动。
 *
 * @author RawChen
 */
@Slf4j
@Component
public class RefreshRssFeedsHandler implements JobHandler {

    /**
     * 单个订阅源单次最多处理的条目数默认值
     */
    private static final int DEFAULT_MAX_ITEMS = 50;

    /**
     * 并发抓取数默认值
     */
    private static final int DEFAULT_CONCURRENCY = 3;

    /**
     * 朋友圈保留条数默认值
     */
    private static final int DEFAULT_MOMENT_LIMIT = 1000;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private RssFetchService rssFetchService;

    @Override
    public String execute(JobDataMap context) {
        int maxItems = DEFAULT_MAX_ITEMS;
        int concurrency = DEFAULT_CONCURRENCY;
        int momentLimit = DEFAULT_MOMENT_LIMIT;

        String handlerParamsJson = context.getString("handlerParams");
        if (handlerParamsJson != null && !handlerParamsJson.trim().isEmpty()) {
            try {
                JsonNode paramsNode = objectMapper.readTree(handlerParamsJson);
                maxItems = readInt(paramsNode, "maxItems", DEFAULT_MAX_ITEMS);
                concurrency = readInt(paramsNode, "concurrency", DEFAULT_CONCURRENCY);
                momentLimit = readInt(paramsNode, "momentLimit", DEFAULT_MOMENT_LIMIT);
            } catch (Exception e) {
                log.error("解析处理器参数失败: {}", handlerParamsJson, e);
                return "解析处理器参数失败: " + e.getMessage();
            }
        }

        log.info("开始刷新RSS订阅源: maxItems={}, concurrency={}, momentLimit={}",
                maxItems, concurrency, momentLimit);

        try {
            RssFetchResultVO result = rssFetchService.fetchAll(maxItems, concurrency, momentLimit);
            StringBuilder sb = new StringBuilder(result.getMessage());
            if (!result.getErrors().isEmpty()) {
                sb.append("；失败订阅源: ");
                for (int i = 0; i < result.getErrors().size() && i < 5; i++) {
                    RssFetchResultVO.FeedError error = result.getErrors().get(i);
                    sb.append(error.getTitle()).append("(").append(error.getMessage()).append(") ");
                }
            }
            return sb.toString();
        } catch (Exception e) {
            log.error("刷新RSS订阅源异常", e);
            return "刷新RSS订阅源失败: " + e.getMessage();
        }
    }

    @Override
    public String getName() {
        return "refreshRssFeeds";
    }

    @Override
    public String getDescription() {
        return "刷新RSS订阅源";
    }

    @Override
    public List<HandlerParam> getParams() {
        return Arrays.asList(
                HandlerParam.builder()
                        .name("maxItems")
                        .label("单源最大条数")
                        .type("number")
                        .required(false)
                        .defaultValue(String.valueOf(DEFAULT_MAX_ITEMS))
                        .min(1)
                        .max(500)
                        .tooltip("单次刷新每个订阅源最多处理的条目数，数值越大内存占用越高")
                        .build(),
                HandlerParam.builder()
                        .name("concurrency")
                        .label("并发数")
                        .type("number")
                        .required(false)
                        .defaultValue(String.valueOf(DEFAULT_CONCURRENCY))
                        .min(1)
                        .max(10)
                        .tooltip("同时抓取的订阅源数量，内存紧张时建议调小")
                        .build(),
                HandlerParam.builder()
                        .name("momentLimit")
                        .label("朋友圈条数")
                        .type("number")
                        .required(false)
                        .defaultValue(String.valueOf(DEFAULT_MOMENT_LIMIT))
                        .min(100)
                        .max(5000)
                        .tooltip("同步到朋友圈的条目数量")
                        .build()
        );
    }

    /**
     * 读取整型参数
     */
    private int readInt(JsonNode node, String field, int defaultValue) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return defaultValue;
        }
        try {
            return node.get(field).asInt(defaultValue);
        } catch (Exception e) {
            return defaultValue;
        }
    }
}
