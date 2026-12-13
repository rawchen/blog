package com.rawchen.blog.service.music;

import com.rawchen.blog.vo.MusicLyricVO;
import com.rawchen.blog.vo.MusicUrlVO;
import com.rawchen.blog.vo.MusicVO;

import java.util.List;

/**
 * 音乐平台提供者
 *
 * <p>参考 Meting 项目（https://github.com/metowolf/Meting）的 Provider 设计：
 * 每个平台实现搜索、详情、播放链接、歌词、歌单等能力，
 * 由 {@link com.rawchen.blog.service.impl.MusicServiceImpl} 按 source 分发。</p>
 *
 * @author RawChen
 */
public interface MusicPlatform {

    /**
     * 网易云音乐
     */
    String SOURCE_NETEASE = "netease";

    /**
     * 酷狗音乐
     */
    String SOURCE_KUGOU = "kugou";

    /**
     * 腾讯QQ音乐
     */
    String SOURCE_TENCENT = "tencent";

    /**
     * 平台标识（netease / kugou / tencent）
     */
    String source();

    /**
     * 搜索歌曲
     *
     * @param keyword 关键词
     * @param limit   数量限制
     * @return 歌曲列表
     */
    List<MusicVO> search(String keyword, Integer limit);

    /**
     * 获取歌曲详情
     */
    MusicVO song(String id);

    /**
     * 获取播放链接
     *
     * @param id 歌曲ID
     * @param br 码率（kbps）
     */
    MusicUrlVO url(String id, Integer br);

    /**
     * 获取歌词
     */
    MusicLyricVO lyric(String id);

    /**
     * 获取歌单歌曲列表
     */
    List<MusicVO> playlist(String id);

    /**
     * 获取专辑歌曲列表
     */
    List<MusicVO> album(String id);

    /**
     * 获取歌手的歌曲列表
     */
    List<MusicVO> artist(String id, Integer limit);
}
