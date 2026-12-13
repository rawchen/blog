package com.rawchen.blog.service;

import com.rawchen.blog.vo.MusicLyricVO;
import com.rawchen.blog.vo.MusicUrlVO;
import com.rawchen.blog.vo.MusicVO;

import java.util.List;

/**
 * 音乐服务接口
 *
 * <p>支持网易云音乐、酷狗音乐、腾讯QQ音乐三个平台，
 * 通过 source 参数选择具体平台，默认使用网易云音乐。</p>
 *
 * @author RawChen
 */
public interface MusicService {

    /**
     * 搜索歌曲
     *
     * @param source  音乐平台（netease / kugou / tencent）
     * @param keyword 关键词
     * @param limit   限制数量
     * @return 歌曲列表
     */
    List<MusicVO> search(String source, String keyword, Integer limit);

    /**
     * 获取歌曲详情
     *
     * @param source 音乐平台
     * @param id     歌曲ID
     * @return 歌曲信息
     */
    MusicVO song(String source, String id);

    /**
     * 获取歌曲播放链接
     *
     * @param source 音乐平台
     * @param id     歌曲ID
     * @param br     码率
     * @return 播放链接
     */
    MusicUrlVO url(String source, String id, Integer br);

    /**
     * 获取歌词
     *
     * @param source 音乐平台
     * @param id     歌曲ID
     * @return 歌词
     */
    MusicLyricVO lyric(String source, String id);

    /**
     * 获取歌单
     *
     * @param source 音乐平台
     * @param id     歌单ID
     * @return 歌曲列表
     */
    List<MusicVO> playlist(String source, String id);

    /**
     * 获取专辑
     *
     * @param source 音乐平台
     * @param id     专辑ID
     * @return 歌曲列表
     */
    List<MusicVO> album(String source, String id);

    /**
     * 获取艺术家热门歌曲
     *
     * @param source 音乐平台
     * @param id     艺术家ID
     * @param limit  限制数量
     * @return 歌曲列表
     */
    List<MusicVO> artist(String source, String id, Integer limit);
}
