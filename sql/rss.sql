-- ============================================================
-- RSS 订阅自研模块建表脚本
-- 用于替代 FreshRSS（PHP）实现，集成到博客系统内部
-- 字符集: utf8mb4
-- ============================================================

-- ------------------------------------------------------------
-- RSS 订阅源
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `blog_rss_feed` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `title` varchar(255) NOT NULL DEFAULT '' COMMENT '订阅源标题',
  `url` varchar(1024) NOT NULL COMMENT '订阅地址',
  `url_hash` char(32) NOT NULL COMMENT 'md5(url) 唯一标识，用于去重',
  `site_url` varchar(1024) DEFAULT NULL COMMENT '站点首页',
  `icon` varchar(1024) DEFAULT NULL COMMENT '站点图标(绝对URL)',
  `description` varchar(1024) DEFAULT NULL COMMENT '订阅源描述',
  `category` varchar(64) NOT NULL DEFAULT '默认' COMMENT '分组',
  `etag` varchar(255) DEFAULT NULL COMMENT '条件请求 ETag',
  `last_modified` varchar(64) DEFAULT NULL COMMENT '条件请求 Last-Modified',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态 1启用 0停用',
  `fetch_interval` int NOT NULL DEFAULT '30' COMMENT '刷新间隔(分钟)',
  `last_fetch_time` datetime DEFAULT NULL COMMENT '最后抓取时间',
  `last_fetch_status` tinyint DEFAULT NULL COMMENT '最后抓取结果 1成功 0失败',
  `last_fetch_message` varchar(500) DEFAULT NULL COMMENT '最后抓取信息',
  `error_count` int NOT NULL DEFAULT '0' COMMENT '连续失败次数',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT '0' COMMENT '是否删除 0否 1是',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_url_hash` (`url_hash`),
  KEY `idx_status` (`status`, `is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RSS订阅源';

-- ------------------------------------------------------------
-- RSS 条目
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `blog_rss_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `feed_id` bigint NOT NULL COMMENT '所属订阅源ID',
  `guid` varchar(512) NOT NULL DEFAULT '' COMMENT '源内唯一标识',
  `guid_hash` char(32) NOT NULL COMMENT 'md5(feedId|guid) 唯一标识，用于去重',
  `title` varchar(512) NOT NULL DEFAULT '' COMMENT '标题',
  `link` varchar(1024) DEFAULT NULL COMMENT '原文链接',
  `author` varchar(255) DEFAULT NULL COMMENT '作者',
  `site_name` varchar(255) DEFAULT NULL COMMENT '站点名称',
  `summary` varchar(1024) DEFAULT NULL COMMENT '纯文本摘要',
  `img` varchar(1024) DEFAULT NULL COMMENT '首图地址',
  `content` mediumtext COMMENT 'HTML正文',
  `published_time` datetime DEFAULT NULL COMMENT '发布时间',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT '0' COMMENT '是否删除 0否 1是',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_guid_hash` (`guid_hash`),
  KEY `idx_feed_time` (`feed_id`, `published_time`),
  KEY `idx_published` (`published_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RSS条目';
