-- ============================================================
-- 友链接入 RSS 订阅源：blog_friend_link 表结构调整
-- 背景：前台申请友链时可填写 Feed 订阅源地址，
--       后台审核通过后自动接入 RSS 订阅源
-- 说明：本脚本只需执行一次
-- ============================================================

ALTER TABLE `blog_friend_link`
  ADD COLUMN `rss_url` varchar(1024) DEFAULT NULL COMMENT 'RSS订阅源地址' AFTER `description`,
  ADD COLUMN `rss_feed_id` bigint DEFAULT NULL COMMENT '已接入的RSS订阅源ID' AFTER `rss_url`;

-- 若上一步提示 Duplicate column，说明字段已存在，可忽略
