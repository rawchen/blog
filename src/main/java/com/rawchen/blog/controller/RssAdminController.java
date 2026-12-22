package com.rawchen.blog.controller;

import com.rawchen.blog.annotation.OperationLogAnnotation;
import com.rawchen.blog.common.PageResult;
import com.rawchen.blog.common.R;
import com.rawchen.blog.dto.RssFeedDTO;
import com.rawchen.blog.enums.OperationType;
import com.rawchen.blog.enums.TargetType;
import com.rawchen.blog.exception.BusinessException;
import com.rawchen.blog.service.RssFeedService;
import com.rawchen.blog.service.RssFetchService;
import com.rawchen.blog.vo.RssFeedVO;
import com.rawchen.blog.vo.RssImportResultVO;
import com.rawchen.blog.vo.RssItemVO;
import com.rawchen.blog.vo.RssStatVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * RSS订阅源后台管理控制器
 * <p>
 * 用于管理订阅源、抓取内容与导入OPML订阅列表。
 * 路径 /api/rss/admin/** 自动继承 SecurityConfig 中后台接口的角色鉴权规则。
 *
 * @author RawChen
 */
@Slf4j
@Api(tags = "RSS订阅管理")
@RestController
@RequestMapping("/api/rss/admin")
public class RssAdminController {

    @Autowired
    private RssFeedService rssFeedService;

    @Autowired
    private RssFetchService rssFetchService;

    // ========== 订阅源管理 ==========

    @ApiOperation("分页查询订阅源")
    @GetMapping("/feed/page")
    public R<PageResult<RssFeedVO>> pageFeed(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return R.ok(rssFeedService.pageFeed(current, size, keyword, status));
    }

    @ApiOperation("获取订阅源详情")
    @GetMapping("/feed/{id}")
    public R<RssFeedVO> getFeed(@PathVariable Long id) {
        return R.ok(rssFeedService.getFeed(id));
    }

    @ApiOperation("新增或更新订阅源")
    @PostMapping("/feed")
    @PreAuthorize("hasRole('ADMIN')")
    @OperationLogAnnotation(type = OperationType.UPDATE, target = TargetType.RSS_FEED, description = "保存RSS订阅源", recordDetail = true)
    public R<RssFeedVO> saveFeed(@Valid @RequestBody RssFeedDTO dto) {
        return R.ok(rssFeedService.saveFeed(dto));
    }

    @ApiOperation("删除订阅源")
    @DeleteMapping("/feed/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @OperationLogAnnotation(type = OperationType.DELETE, target = TargetType.RSS_FEED, description = "删除RSS订阅源")
    public R<Void> removeFeed(@PathVariable Long id) {
        rssFeedService.removeFeed(id);
        return R.ok();
    }

    @ApiOperation("更新订阅源状态")
    @PutMapping("/feed/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        rssFeedService.updateStatus(id, status);
        return R.ok();
    }

    @ApiOperation("立即抓取指定订阅源")
    @PostMapping("/feed/{id}/refresh")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Object> refreshFeed(@PathVariable Long id) {
        return R.ok(rssFetchService.fetchFeed(id, 50));
    }

    @ApiOperation("立即刷新全部订阅源（异步）")
    @PostMapping("/refresh")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> refreshAll() {
        rssFeedService.refreshAllAsync();
        return R.ok();
    }

    @ApiOperation("重新解析订阅源站点图标")
    @PostMapping("/feed/{id}/icon")
    @PreAuthorize("hasRole('ADMIN')")
    @OperationLogAnnotation(type = OperationType.UPDATE, target = TargetType.RSS_FEED, description = "刷新RSS订阅源图标")
    public R<String> refreshIcon(@PathVariable Long id) {
        return R.ok(rssFeedService.refreshIcon(id));
    }

    // ========== OPML导入 ==========

    @ApiOperation("导入OPML订阅列表（文件）")
    @PostMapping("/import/opml")
    @PreAuthorize("hasRole('ADMIN')")
    public R<RssImportResultVO> importOpmlFile(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择OPML文件");
        }
        try {
            String content = new String(file.getBytes(), StandardCharsets.UTF_8);
            return R.ok(rssFeedService.importOpml(content));
        } catch (Exception e) {
            log.error("OPML文件导入失败", e);
            throw new BusinessException("OPML文件解析失败: " + e.getMessage());
        }
    }

    @ApiOperation("导入OPML订阅列表（文本）")
    @PostMapping("/import/opml/text")
    @PreAuthorize("hasRole('ADMIN')")
    public R<RssImportResultVO> importOpmlText(@RequestBody String content) {
        return R.ok(rssFeedService.importOpml(content));
    }

    // ========== 条目管理 ==========

    @ApiOperation("分页查询RSS条目")
    @GetMapping("/item/page")
    public R<PageResult<RssItemVO>> pageItem(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size,
            @RequestParam(required = false) Long feedId,
            @RequestParam(required = false) String keyword) {
        return R.ok(rssFeedService.pageItem(current, size, feedId, keyword));
    }

    @ApiOperation("删除RSS条目")
    @DeleteMapping("/item/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> removeItem(@PathVariable Long id) {
        rssFeedService.removeItem(id);
        return R.ok();
    }

    // ========== 统计 ==========

    @ApiOperation("获取RSS统计信息")
    @GetMapping("/stat")
    public R<RssStatVO> stat() {
        return R.ok(rssFeedService.stat());
    }

    @ApiOperation("获取RSS分组列表")
    @GetMapping("/category/list")
    public R<List<String>> categoryList() {
        return R.ok(rssFeedService.listCategories());
    }
}
