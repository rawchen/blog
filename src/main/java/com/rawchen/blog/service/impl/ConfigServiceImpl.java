package com.rawchen.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.rawchen.blog.config.OssConfig;
import com.rawchen.blog.dto.ConfigDTO;
import com.rawchen.blog.entity.Config;
import com.rawchen.blog.mapper.ConfigMapper;
import com.rawchen.blog.service.ConfigService;
import com.rawchen.blog.vo.SiteConfigVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 配置服务实现
 *
 * @author RawChen
 */
@Slf4j
@Service
public class ConfigServiceImpl extends ServiceImpl<ConfigMapper, Config> implements ConfigService {

    @Autowired
    private ConfigMapper configMapper;

    @Autowired
    private OssConfig ossConfig;

    // 配置键常量（数据库存储用下划线格式）
    private static final String KEY_SITE_NAME = "site_name";
    private static final String KEY_SITE_URL = "site_url";
    private static final String KEY_SITE_DESCRIPTION = "site_description";
    private static final String KEY_SITE_KEYWORDS = "site_keywords";
    private static final String KEY_SITE_LOGO = "site_logo";
    private static final String KEY_SITE_LOGO_DARK = "site_logo_dark";
    private static final String KEY_SITE_FOOTER_LOGO = "site_footer_logo";
    private static final String KEY_SITE_FOOTER_LOGO_DARK = "site_footer_logo_dark";
    private static final String KEY_SITE_FAVICON = "site_favicon";
    private static final String KEY_FOOTER_INFO = "footer_info";
    private static final String KEY_SITE_ICP = "site_icp";
    private static final String KEY_GITHUB_URL = "github_url";
    private static final String KEY_TELEGRAM_URL = "telegram_url";
    private static final String KEY_WEIBO_URL = "weibo_url";
    private static final String KEY_ZHIHU_URL = "zhihu_url";
    private static final String KEY_TWITTER_URL = "twitter_url";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_QQ_NUMBER = "qq_number";
    private static final String KEY_STATS_URL = "stats_url";
    private static final String KEY_TRACKING_CODE = "tracking_code";
    private static final String KEY_OSS_ENABLED = "oss_enabled";
    private static final String KEY_OSS_STYLE_ARTICLE = "oss_style_article";
    private static final String KEY_OSS_STYLE_COVER = "oss_style_cover";
    private static final String KEY_OSS_STYLE_LOGO = "oss_style_logo";
    private static final String KEY_GRAVATAR_DOMAIN = "gravatar_domain";
    private static final String KEY_COMMENT_ENABLED = "comment_enabled";
    private static final String KEY_MAIL_ENABLED = "mail_enabled";
    private static final String KEY_SITE_CREATE_DATE = "site_create_date";
    private static final String KEY_SKILL_LIST = "skill_list";
    private static final String KEY_TYPEWRITER_ENABLED = "typewriter_enabled";
    private static final String KEY_HTML_RENDER_ENABLED = "html_render_enabled";
    private static final String KEY_REWARD_ENABLED = "reward_enabled";
    private static final String KEY_RELATED_POSTS_ENABLED = "related_posts_enabled";
    private static final String KEY_ARTICLE_PAGE_SIZE = "article_page_size";
    private static final String KEY_MUSIC_U = "music_u";
    private static final String KEY_NAV_LINKS = "nav_links";

    @Override
    public SiteConfigVO getSiteConfig() {
        SiteConfigVO vo = new SiteConfigVO();

        vo.setSiteName(getConfigByKey(KEY_SITE_NAME, "我的博客"));
        vo.setSiteUrl(getConfigByKey(KEY_SITE_URL, "https://example.com"));
        vo.setSiteDescription(getConfigByKey(KEY_SITE_DESCRIPTION, "一个简单的博客系统"));
        vo.setSiteKeywords(getConfigByKey(KEY_SITE_KEYWORDS, "博客,技术"));
        vo.setSiteLogo(getConfigByKey(KEY_SITE_LOGO));
        vo.setSiteLogoDark(getConfigByKey(KEY_SITE_LOGO_DARK));
        vo.setSiteFooterLogo(getConfigByKey(KEY_SITE_FOOTER_LOGO));
        vo.setSiteFooterLogoDark(getConfigByKey(KEY_SITE_FOOTER_LOGO_DARK));
        vo.setSiteFavicon(getConfigByKey(KEY_SITE_FAVICON));
        vo.setFooterInfo(getConfigByKey(KEY_FOOTER_INFO));
        vo.setSiteIcp(getConfigByKey(KEY_SITE_ICP));
        vo.setGithubUrl(getConfigByKey(KEY_GITHUB_URL));
        vo.setTelegramUrl(getConfigByKey(KEY_TELEGRAM_URL));
        vo.setWeiboUrl(getConfigByKey(KEY_WEIBO_URL));
        vo.setZhihuUrl(getConfigByKey(KEY_ZHIHU_URL));
        vo.setTwitterUrl(getConfigByKey(KEY_TWITTER_URL));
        vo.setEmail(getConfigByKey(KEY_EMAIL));
        vo.setQqNumber(getConfigByKey(KEY_QQ_NUMBER));
        vo.setStatsUrl(getConfigByKey(KEY_STATS_URL));
        vo.setTrackingCode(getConfigByKey(KEY_TRACKING_CODE));
        vo.setOssEnabled(Boolean.parseBoolean(getConfigByKey(KEY_OSS_ENABLED, "true")));
        vo.setOssDomain(ossConfig.getCustomDomain());
        vo.setOssStyleArticle(getConfigByKey(KEY_OSS_STYLE_ARTICLE));
        vo.setOssStyleCover(getConfigByKey(KEY_OSS_STYLE_COVER));
        vo.setOssStyleLogo(getConfigByKey(KEY_OSS_STYLE_LOGO));
        vo.setGravatarDomain(getConfigByKey(KEY_GRAVATAR_DOMAIN));
        vo.setCommentEnabled(Boolean.parseBoolean(getConfigByKey(KEY_COMMENT_ENABLED, "false")));
        vo.setMailEnabled(Boolean.parseBoolean(getConfigByKey(KEY_MAIL_ENABLED, "false")));
        vo.setTotalPv(getConfigByKey("total_pv", "0"));
        vo.setTotalUv(getConfigByKey("total_uv", "0"));
        vo.setSiteCreateDate(getConfigByKey(KEY_SITE_CREATE_DATE, "2026-01-01"));
        vo.setSkillList(getConfigByKey(KEY_SKILL_LIST, "写博客,去看海,极简化"));
        vo.setTypewriterEnabled(Boolean.parseBoolean(getConfigByKey(KEY_TYPEWRITER_ENABLED, "true")));
        vo.setHtmlRenderEnabled(Boolean.parseBoolean(getConfigByKey(KEY_HTML_RENDER_ENABLED, "false")));
        vo.setRewardEnabled(Boolean.parseBoolean(getConfigByKey(KEY_REWARD_ENABLED, "true")));
        vo.setRelatedPostsEnabled(Boolean.parseBoolean(getConfigByKey(KEY_RELATED_POSTS_ENABLED, "true")));
        vo.setArticlePageSize(Integer.parseInt(getConfigByKey(KEY_ARTICLE_PAGE_SIZE, "5")));
        vo.setNavLinks(getConfigByKey(KEY_NAV_LINKS));

        return vo;
    }

    @Override
    public List<Config> getAllConfig() {
        return configMapper.selectList(new LambdaQueryWrapper<Config>()
                .orderByAsc(Config::getConfigKey));
    }

    @Override
    public String getConfigByKey(String key) {
        return getConfigByKey(key, null);
    }

    @Override
    public String getConfigByKey(String key, String defaultValue) {
        Config config = configMapper.selectOne(new LambdaQueryWrapper<Config>()
                .eq(Config::getConfigKey, key));

        if (config != null && StringUtils.hasText(config.getConfigValue())) {
            return config.getConfigValue();
        }
        return defaultValue;
    }

    @Override
    public Map<String, String> getConfigsByKeys(List<String> keys) {
        List<Config> configs = configMapper.selectList(new LambdaQueryWrapper<Config>()
                .in(Config::getConfigKey, keys));

        Map<String, String> result = new HashMap<>();
        for (Config config : configs) {
            result.put(config.getConfigKey(), config.getConfigValue());
        }
        return result;
    }

    @Override
    public void updateConfig(ConfigDTO dto) {
        Config config = configMapper.selectOne(new LambdaQueryWrapper<Config>()
                .eq(Config::getConfigKey, dto.getConfigKey()));

        if (config == null) {
            // 新增
            config = new Config();
            config.setConfigKey(dto.getConfigKey());
            config.setConfigValue(dto.getConfigValue());
            config.setConfigType(dto.getConfigType());
            config.setDescription(dto.getDescription());
            configMapper.insert(config);
        } else {
            // 更新
            config.setConfigValue(dto.getConfigValue());
            if (StringUtils.hasText(dto.getConfigType())) {
                config.setConfigType(dto.getConfigType());
            }
            if (StringUtils.hasText(dto.getDescription())) {
                config.setDescription(dto.getDescription());
            }
            configMapper.updateById(config);
        }
        log.info("更新配置: {} = {}", dto.getConfigKey(), dto.getConfigValue());
    }

    @Override
    public void updateConfigs(List<ConfigDTO> configs) {
        for (ConfigDTO config : configs) {
            updateConfig(config);
        }
    }

    @Override
    public void deleteConfig(String key) {
        configMapper.delete(new LambdaQueryWrapper<Config>()
                .eq(Config::getConfigKey, key));
        log.info("删除配置: {}", key);
    }
}
