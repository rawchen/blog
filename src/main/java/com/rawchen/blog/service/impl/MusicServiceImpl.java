package com.rawchen.blog.service.impl;

import cn.hutool.core.util.StrUtil;
import com.rawchen.blog.exception.BusinessException;
import com.rawchen.blog.service.MusicService;
import com.rawchen.blog.service.music.MusicPlatform;
import com.rawchen.blog.vo.MusicLyricVO;
import com.rawchen.blog.vo.MusicUrlVO;
import com.rawchen.blog.vo.MusicVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 音乐服务实现
 *
 * <p>按 source 参数把请求分发到对应平台的实现上，
 * 目前支持网易云音乐（netease）、酷狗音乐（kugou）、腾讯QQ音乐（tencent）。</p>
 *
 * @author RawChen
 */
@Slf4j
@Service
public class MusicServiceImpl implements MusicService {

    /**
     * 平台实现，key 为 source
     */
    private final Map<String, MusicPlatform> platforms = new HashMap<>();

    /**
     * 跨平台回退时的尝试顺序
     */
    private static final String[] FALLBACK_ORDER = {
            MusicPlatform.SOURCE_NETEASE, MusicPlatform.SOURCE_KUGOU, MusicPlatform.SOURCE_TENCENT};

    /**
     * 跨平台回退时最多尝试的平台数量（控制单次请求耗时）
     */
    private static final int FALLBACK_MAX_PLATFORM = 2;

    public MusicServiceImpl(List<MusicPlatform> platformList) {
        for (MusicPlatform platform : platformList) {
            platforms.put(platform.source(), platform);
        }
        log.info("已注册音乐平台: {}", platforms.keySet());
    }

    /**
     * 获取平台实现
     *
     * @param source 平台标识，为空时默认网易云音乐
     */
    private MusicPlatform platform(String source) {
        String key = StrUtil.isBlank(source) ? MusicPlatform.SOURCE_NETEASE : source.trim().toLowerCase();
        MusicPlatform platform = platforms.get(key);
        if (platform == null) {
            throw new BusinessException(400, "不支持的音乐平台: " + source);
        }
        return platform;
    }

    @Override
    public List<MusicVO> search(String source, String keyword, Integer limit) {
        MusicPlatform origin = platform(source);
        List<MusicVO> songs = origin.search(keyword, limit);
        if (songs != null && !songs.isEmpty()) {
            return songs;
        }

        // 首选平台没有结果（如腾讯搜索接口被收紧 / 风控）→ 到其它平台检索同名歌曲，
        // 返回结果会带上各平台自己的 source，前端按真实来源展示
        for (String key : FALLBACK_ORDER) {
            MusicPlatform candidate = platforms.get(key);
            if (candidate == null || candidate.source().equals(origin.source())) {
                continue;
            }
            try {
                List<MusicVO> list = candidate.search(keyword, limit);
                if (list != null && !list.isEmpty()) {
                    log.info("跨平台搜索回退: {} -> {}", origin.source(), candidate.source());
                    return list;
                }
            } catch (Exception e) {
                log.warn("跨平台搜索回退失败[{}]: {}", candidate.source(), e.getMessage());
            }
        }
        return songs == null ? new ArrayList<>() : songs;
    }

    @Override
    public MusicVO song(String source, String id) {
        return platform(source).song(id);
    }

    @Override
    public MusicUrlVO url(String source, String id, Integer br) {
        MusicPlatform origin = platform(source);
        MusicUrlVO vo = origin.url(id, br);
        if (vo == null) {
            return null;
        }
        vo.setSource(origin.source());
        if (StrUtil.isNotBlank(vo.getUrl())) {
            return vo;
        }

        // 首选平台拿不到地址（多为 VIP / 无版权曲目）：到其它平台查找同名可播音源
        MusicUrlVO fallback = fallbackUrl(origin, id, br);
        if (fallback != null) {
            String reason = StrUtil.isBlank(vo.getMessage()) ? "" : "（" + vo.getMessage() + "）";
            fallback.setMessage("原音源不可用" + reason
                    + "，已切换到" + platformLabel(fallback.getSource()) + "的同名音源");
            return fallback;
        }
        return vo;
    }

    /**
     * 跨平台同名歌曲回退
     *
     * <p>同一首歌在不同平台的版权状态并不一致：某平台是 VIP 曲目时，
     * 另一个平台往往收录了免费版权版本。首选平台拿不到地址时，
     * 按「歌名 + 歌手」到其它平台检索同名歌曲并尝试获取播放地址。</p>
     *
     * @param origin 原平台
     * @param id     原平台歌曲 ID
     * @param br     目标码率
     * @return 可用的播放地址，全部平台都没有时返回 null
     */
    private MusicUrlVO fallbackUrl(MusicPlatform origin, String id, Integer br) {
        MusicVO originSong;
        try {
            originSong = origin.song(id);
        } catch (Exception e) {
            log.warn("跨平台回退获取原歌曲信息失败: {}", e.getMessage());
            return null;
        }
        if (originSong == null || StrUtil.isBlank(originSong.getName())) {
            return null;
        }

        String name = originSong.getName();
        String artist = originSong.getArtist();
        int tried = 0;
        for (String key : FALLBACK_ORDER) {
            if (tried >= FALLBACK_MAX_PLATFORM) {
                break;
            }
            MusicPlatform candidate = platforms.get(key);
            if (candidate == null || candidate.source().equals(origin.source())) {
                continue;
            }
            tried++;
            try {
                List<MusicVO> list = candidate.search(name, 6);
                if (list == null || list.isEmpty()) {
                    continue;
                }
                for (MusicVO item : list) {
                    if (!sameSong(item, name, artist)) {
                        continue;
                    }
                    MusicUrlVO vo = candidate.url(item.getId(), br);
                    if (vo != null && StrUtil.isNotBlank(vo.getUrl())) {
                        vo.setSource(candidate.source());
                        vo.setSongId(item.getId());
                        vo.setVip(item.getVip());
                        log.info("跨平台回退成功: {} -> {} ({} / {})",
                                origin.source(), candidate.source(), name, artist);
                        return vo;
                    }
                }
            } catch (Exception e) {
                log.warn("跨平台回退失败[{}]: {}", candidate.source(), e.getMessage());
            }
        }
        return null;
    }

    /**
     * 判断是否为同一首歌
     *
     * <p>歌名去掉括号内容与空白后需完全一致，歌手需存在交集。</p>
     */
    private boolean sameSong(MusicVO item, String name, String artist) {
        if (item == null || StrUtil.isBlank(item.getName())) {
            return false;
        }
        if (!normalizeName(item.getName()).equals(normalizeName(name))) {
            return false;
        }
        if (StrUtil.isBlank(artist) || StrUtil.isBlank(item.getArtist())) {
            return true;
        }
        for (String one : artist.split("[,、/&]")) {
            for (String two : item.getArtist().split("[,、/&]")) {
                String a = one.trim();
                String b = two.trim();
                if (a.isEmpty() || b.isEmpty()) {
                    continue;
                }
                if (a.equals(b) || a.contains(b) || b.contains(a)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 歌名标准化：去掉括号内容与空白，便于跨平台匹配
     */
    private String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        return name.replaceAll("[（(].*?[)）]", "")
                .replaceAll("\\s+", "")
                .toLowerCase();
    }

    /**
     * 平台中文名
     */
    private String platformLabel(String source) {
        if (MusicPlatform.SOURCE_NETEASE.equals(source)) {
            return "网易云音乐";
        }
        if (MusicPlatform.SOURCE_KUGOU.equals(source)) {
            return "酷狗音乐";
        }
        if (MusicPlatform.SOURCE_TENCENT.equals(source)) {
            return "QQ音乐";
        }
        return source;
    }

    @Override
    public MusicLyricVO lyric(String source, String id) {
        return platform(source).lyric(id);
    }

    @Override
    public List<MusicVO> playlist(String source, String id) {
        return platform(source).playlist(id);
    }

    @Override
    public List<MusicVO> album(String source, String id) {
        return platform(source).album(id);
    }

    @Override
    public List<MusicVO> artist(String source, String id, Integer limit) {
        return platform(source).artist(id, limit);
    }
}
