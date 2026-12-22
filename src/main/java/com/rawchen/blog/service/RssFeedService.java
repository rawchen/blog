package com.rawchen.blog.service;

import com.rawchen.blog.common.PageResult;
import com.rawchen.blog.dto.RssFeedDTO;
import com.rawchen.blog.vo.RssFeedVO;
import com.rawchen.blog.vo.RssImportResultVO;
import com.rawchen.blog.vo.RssItemVO;
import com.rawchen.blog.vo.RssStatVO;

import java.util.List;

/**
 * RSS订阅源服务
 *
 * @author RawChen
 */
public interface RssFeedService {

    /**
     * 分页查询订阅源
     */
    PageResult<RssFeedVO> pageFeed(long current, long size, String keyword, Integer status);

    /**
     * 查询订阅源详情
     */
    RssFeedVO getFeed(Long id);

    /**
     * 新增或更新订阅源
     */
    RssFeedVO saveFeed(RssFeedDTO dto);

    /**
     * 按订阅地址新增订阅源（已存在则直接返回已有订阅源ID，不重复创建）
     *
     * @param dto 订阅源信息，url 必填
     * @return 订阅源ID
     */
    Long createFeedIfAbsent(RssFeedDTO dto);

    /**
     * 删除订阅源（同时删除其条目）
     */
    void removeFeed(Long id);

    /**
     * 更新订阅源状态
     */
    void updateStatus(Long id, Integer status);

    /**
     * 重新解析站点图标（抓取站点首页HTML解析icon声明并转存OSS）并覆盖原图标
     *
     * @param id 订阅源ID
     * @return 新的图标地址，解析失败时抛出业务异常
     */
    String refreshIcon(Long id);

    /**
     * 导入OPML订阅列表
     */
    RssImportResultVO importOpml(String content);

    /**
     * 统计信息
     */
    RssStatVO stat();

    /**
     * 分页查询条目
     */
    PageResult<RssItemVO> pageItem(long current, long size, Long feedId, String keyword);

    /**
     * 删除条目
     */
    void removeItem(Long id);

    /**
     * 查询所有分组
     */
    List<String> listCategories();

    /**
     * 异步刷新全部订阅源
     */
    void refreshAllAsync();
}
