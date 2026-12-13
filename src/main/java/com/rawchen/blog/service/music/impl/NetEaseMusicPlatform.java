package com.rawchen.blog.service.music.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.rawchen.blog.service.ConfigService;
import com.rawchen.blog.service.music.AbstractMusicPlatform;
import com.rawchen.blog.util.NetEaseCryptoUtil;
import com.rawchen.blog.vo.MusicLyricVO;
import com.rawchen.blog.vo.MusicUrlVO;
import com.rawchen.blog.vo.MusicVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 网易云音乐平台
 *
 * <p>使用 EAPI 加密接口实现搜索、详情、播放链接、歌词、歌单等能力。</p>
 *
 * @author RawChen
 */
@Slf4j
@Component
public class NetEaseMusicPlatform extends AbstractMusicPlatform {

    @Autowired
    private ConfigService configService;

    private static final String BASE_URL = "https://music.163.com";

    /**
     * 获取请求头
     */
    private Map<String, String> getHeaders() {
        Map<String, String> headers = new HashMap<>();
        String deviceId = NetEaseCryptoUtil.generateDeviceId();
        String timestamp = String.valueOf(System.currentTimeMillis());
        String requestId = timestamp + String.format("%04d", (int) (Math.random() * 1000));
        String musicU = configService.getConfigByKey("music_u", "");

        headers.put("User-Agent", "Mozilla/5.0 (Linux; Android 11; M2007J3SC Build/RKQ1.200826.002; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/77.0.3865.120 MQQBrowser/6.2 TBS/045714 Mobile Safari/537.36 NeteaseMusic/8.7.01");
        headers.put("Referer", "music.163.com");
        headers.put("Cookie", String.format("osver=android; appver=8.7.01; os=android; deviceId=%s; channel=netease; requestId=%s; __remember_me=true; MUSIC_U=%s", deviceId, requestId, musicU));
        headers.put("Content-Type", "application/x-www-form-urlencoded");
        headers.put("Accept", "*/*");
        headers.put("Accept-Language", "zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7");
        return headers;
    }

    /**
     * 发送EAPI请求
     * 注意：EAPI的URL是 /eapi/xxx，加密时用的路径是 /api/xxx
     */
    private JSONObject sendEapiRequest(String apiPath, Map<String, Object> body) {
        try {
            // apiPath 格式: /api/v3/song/detail/
            // eapiPath 格式: /eapi/v3/song/detail/ (替换 api 为 eapi)
            String eapiPath = apiPath.replace("/api/", "/eapi/");
            String url = BASE_URL + eapiPath;
            String bodyJson = JSONUtil.toJsonStr(body);
            String params = NetEaseCryptoUtil.eapiEncrypt(apiPath, bodyJson);

            log.debug("EAPI请求: url={}, apiPath={}, body={}", url, apiPath, bodyJson);

            Map<String, String> headers = getHeaders();
            String result;
            // 必须及时关闭响应，否则底层 HttpURLConnection 不会被断开，
            // 连接与缓冲区会一直占用，直到 GC 回收
            try (HttpResponse response = HttpRequest.post(url)
                    .headerMap(headers, true)
                    .body("params=" + params)
                    .timeout(TIMEOUT)
                    .execute()) {
                result = response.body();
                log.debug("EAPI响应状态: {}", response.getStatus());
            }
            result = result == null ? "" : result;
            log.debug("EAPI响应: {}", result.length() > 1000 ? result.substring(0, 1000) + "..." : result);

            if (result.contains("\"code\":")) {
                JSONObject jsonObj = JSONUtil.parseObj(result);
                int code = jsonObj.getInt("code", -1);
                if (code != 200 && code != -1) {
                    log.warn("EAPI返回错误码: {}, 消息: {}", code, jsonObj.getStr("message"));
                }
            }

            return JSONUtil.parseObj(result);
        } catch (Exception e) {
            log.error("发送EAPI请求失败: path={}", apiPath, e);
            return new JSONObject();
        }
    }

    @Override
    public String source() {
        return SOURCE_NETEASE;
    }

    @Override
    public List<MusicVO> search(String keyword, Integer limit) {
        if (limit == null || limit <= 0) {
            limit = DEFAULT_LIMIT;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("s", keyword);
        body.put("type", 1); // 1: 单曲
        body.put("limit", limit);
        body.put("total", "true");
        body.put("offset", 0);

        JSONObject result = sendEapiRequest("/api/cloudsearch/pc", body);

        List<MusicVO> list = new ArrayList<>();
        if (result.containsKey("result")) {
            JSONObject resultObj = result.getJSONObject("result");
            if (resultObj != null && resultObj.containsKey("songs")) {
                JSONArray songs = resultObj.getJSONArray("songs");
                for (int i = 0; i < songs.size(); i++) {
                    JSONObject song = songs.getJSONObject(i);
                    MusicVO vo = convertSongJsonToVO(song);
                    if (vo != null) {
                        // 不在这里逐条请求播放链接（N+1）：一次搜索会产生 limit 次额外 HTTP 请求，
                        // 每次最长阻塞 20 秒。播放链接改由前端在真正播放时按需请求 /api/music/url/{id}
                        if (StrUtil.isNotBlank(vo.getId())) {
                            // 歌词链接（前端播放器直接按该地址拉取 LRC 文本）
                            fillLrc(vo);
                        }
                        list.add(vo);
                    }
                }
            }
        }

        return list;
    }

    @Override
    public MusicVO song(String id) {
        Map<String, Object> body = new HashMap<>();
        body.put("c", "[{\"id\":" + id + ",\"v\":0}]");

        JSONObject result = sendEapiRequest("/api/v3/song/detail/", body);

        if (result.containsKey("songs")) {
            JSONArray songs = result.getJSONArray("songs");
            if (songs != null && !songs.isEmpty()) {
                JSONObject song = songs.getJSONObject(0);
                MusicVO vo = convertSongJsonToVO(song);
                // 获取播放链接
                if (vo != null) {
                    MusicUrlVO urlVo = url(id, 320);
                    if (urlVo != null) {
                        vo.setUrl(urlVo.getUrl());
                    }
                    // 设置歌词链接
                    fillLrc(vo);
                }
                return vo;
            }
        }

        return null;
    }

    @Override
    public MusicUrlVO url(String id, Integer br) {
        if (br == null || br <= 0) {
            br = 320;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("ids", "[" + id + "]");
        body.put("br", br * 1000);

        JSONObject result = sendEapiRequest("/api/song/enhance/player/url", body);

        MusicUrlVO vo = new MusicUrlVO();
        vo.setUrl("");
        vo.setSize(0L);
        vo.setBr(-1);
        if (result.containsKey("data")) {
            JSONArray data = result.getJSONArray("data");
            if (data != null && !data.isEmpty()) {
                JSONObject urlInfo = data.getJSONObject(0);
                String playUrl = urlInfo.getStr("url");
                vo.setUrl(StrUtil.blankToDefault(toHttps(playUrl), ""));
                vo.setSize(urlInfo.getLong("size"));
                vo.setBr(urlInfo.getInt("br") != null ? urlInfo.getInt("br") / 1000 : br);
                vo.setVip(isVipSong(urlInfo));
                if (StrUtil.isBlank(playUrl)) {
                    // 无地址多为 VIP / 付费曲目（fee 1 专辑付费、4 低价；8 为免费）
                    vo.setMessage(isVipSong(urlInfo)
                            ? "该歌曲为 VIP/付费曲目，暂无可用音源"
                            : "未获取到播放地址");
                }
            } else {
                vo.setMessage("未获取到播放地址");
            }
        } else {
            vo.setMessage("未获取到播放地址");
        }

        return vo;
    }

    @Override
    public MusicLyricVO lyric(String id) {
        Map<String, Object> body = new HashMap<>();
        body.put("id", id);
        body.put("os", "linux");
        body.put("lv", -1);
        body.put("kv", -1);
        body.put("tv", -1);

        JSONObject result = sendEapiRequest("/api/song/lyric", body);

        MusicLyricVO vo = new MusicLyricVO();
        if (result.containsKey("lrc")) {
            JSONObject lrc = result.getJSONObject("lrc");
            if (lrc != null) {
                vo.setLyric(lrc.getStr("lyric"));
            }
        }
        if (result.containsKey("tlyric")) {
            JSONObject tlyric = result.getJSONObject("tlyric");
            if (tlyric != null) {
                vo.setTlyric(tlyric.getStr("lyric"));
            }
        }

        return vo;
    }

    @Override
    public List<MusicVO> playlist(String id) {
        Map<String, Object> body = new HashMap<>();
        body.put("s", 0);
        body.put("id", id);
        body.put("n", 1000);
        body.put("t", 0);

        JSONObject result = sendEapiRequest("/api/v6/playlist/detail", body);

        List<MusicVO> list = new ArrayList<>();
        if (result.containsKey("playlist")) {
            JSONObject playlist = result.getJSONObject("playlist");
            if (playlist != null && playlist.containsKey("tracks")) {
                JSONArray tracks = playlist.getJSONArray("tracks");
                for (int i = 0; i < tracks.size(); i++) {
                    JSONObject song = tracks.getJSONObject(i);
                    MusicVO vo = convertSongJsonToVO(song);
                    if (vo != null) {
                        fillLrc(vo);
                        list.add(vo);
                    }
                }
            }
        }

        return list;
    }

    @Override
    public List<MusicVO> album(String id) {
        Map<String, Object> body = new HashMap<>();
        body.put("total", "true");
        body.put("offset", 0);
        body.put("id", id);
        body.put("limit", 1000);
        body.put("ext", "true");
        body.put("private_cloud", "true");

        JSONObject result = sendEapiRequest("/api/v1/album/" + id, body);

        List<MusicVO> list = new ArrayList<>();
        if (result.containsKey("songs")) {
            JSONArray songs = result.getJSONArray("songs");
            for (int i = 0; i < songs.size(); i++) {
                JSONObject song = songs.getJSONObject(i);
                MusicVO vo = convertSongJsonToVO(song);
                if (vo != null) {
                    fillLrc(vo);
                    list.add(vo);
                }
            }
        }

        return list;
    }

    @Override
    public List<MusicVO> artist(String id, Integer limit) {
        if (limit == null || limit <= 0) {
            limit = 50;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("ext", "true");
        body.put("private_cloud", "true");
        body.put("top", limit);
        body.put("id", id);

        JSONObject result = sendEapiRequest("/api/v1/artist/" + id, body);

        List<MusicVO> list = new ArrayList<>();
        if (result.containsKey("hotSongs")) {
            JSONArray songs = result.getJSONArray("hotSongs");
            for (int i = 0; i < songs.size(); i++) {
                JSONObject song = songs.getJSONObject(i);
                MusicVO vo = convertSongJsonToVO(song);
                if (vo != null) {
                    fillLrc(vo);
                    list.add(vo);
                }
            }
        }

        return list;
    }

    /**
     * 将网易云音乐歌曲JSON转换为MusicVO
     */
    private MusicVO convertSongJsonToVO(JSONObject song) {
        if (song == null) {
            return null;
        }

        MusicVO vo = newSong();

        // ID
        Object idObj = song.get("id");
        vo.setId(idObj != null ? String.valueOf(idObj) : null);

        // 歌曲名
        vo.setName(song.getStr("name"));

        // 歌手
        JSONArray artists = song.getJSONArray("ar");
        if (artists == null) {
            artists = song.getJSONArray("artists");
        }
        if (artists != null && !artists.isEmpty()) {
            String artistNames = artists.stream()
                    .map(obj -> {
                        if (obj instanceof JSONObject) {
                            return ((JSONObject) obj).getStr("name");
                        }
                        return "";
                    })
                    .filter(StrUtil::isNotBlank)
                    .collect(Collectors.joining(", "));
            vo.setArtist(artistNames);
        }

        // 专辑
        JSONObject album = song.getJSONObject("al");
        if (album == null) {
            album = song.getJSONObject("album");
        }
        if (album != null) {
            vo.setAlbum(album.getStr("name"));

            // 封面图片
            String picUrl = album.getStr("picUrl");
            if (StrUtil.isBlank(picUrl)) {
                Object picIdObj = album.get("pic_str");
                if (picIdObj == null) {
                    picIdObj = album.get("pic");
                }
                if (picIdObj != null) {
                    picUrl = "https://p3.music.126.net/" + NetEaseCryptoUtil.encryptId(String.valueOf(picIdObj)) + "/" + picIdObj + ".jpg";
                }
            }
            vo.setPic(toHttps(picUrl));
        }

        // VIP 标记：fee 1 专辑付费 / 4 低价单曲；8 表示网易出品（免费）
        vo.setVip(isVipSong(song));

        return vo;
    }

    /**
     * 判断是否为 VIP / 付费曲目
     *
     * <p>网易云 fee 语义：0 免费、1 专辑付费、4 低价单曲、8 网易出品（免费）；
     * {@code privilege.pl} 是可播放码率，为 0 表示没有播放权限，是更准确的判据，
     * 因此优先使用 privilege，其次才回退到 fee。</p>
     */
    private boolean isVipSong(JSONObject song) {
        if (song == null) {
            return false;
        }
        JSONObject privilege = song.getJSONObject("privilege");
        if (privilege != null) {
            Integer pl = privilege.getInt("pl");
            if (pl != null) {
                return pl <= 0;
            }
        }
        Integer fee = song.getInt("fee");
        return fee != null && (fee == 1 || fee == 4);
    }
}
