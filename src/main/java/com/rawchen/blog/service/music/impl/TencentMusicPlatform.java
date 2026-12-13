package com.rawchen.blog.service.music.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.rawchen.blog.service.ConfigService;
import com.rawchen.blog.service.music.AbstractMusicPlatform;
import com.rawchen.blog.vo.MusicLyricVO;
import com.rawchen.blog.vo.MusicUrlVO;
import com.rawchen.blog.vo.MusicVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 腾讯QQ音乐平台
 *
 * <p>参考 Meting 项目的 TencentProvider：
 * 搜索走 c.y.qq.com 的旧版搜索接口，播放链接走 u.y.qq.com 的 vkey 接口，
 * 歌词接口返回的 JSONP 文本中带有 base64 编码的歌词内容。</p>
 *
 * @author RawChen
 */
@Slf4j
@Component
public class TencentMusicPlatform extends AbstractMusicPlatform {

    private static final String SEARCH_URL = "https://c.y.qq.com/soso/fcgi-bin/search_for_qq_cp";
    /**
     * 腾讯音乐新版搜索入口（参考 Meting 1.6.3）
     *
     * <p>老接口 {@link #SEARCH_URL} 已被腾讯逐步收紧，命中率低；
     * 新接口配合 aggr / lossless / cr / new_json 参数返回结果更完整。</p>
     */
    private static final String SEARCH_URL_CLIENT = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp";
    /**
     * 当前可用的搜索入口（返回标准 JSON，old search 接口已频繁返回 HTTP 500）
     */
    private static final String SMARTBOX_URL = "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg";
    private static final String SONG_URL = "https://c.y.qq.com/v8/fcg-bin/fcg_play_single_song.fcg";
    private static final String VKEY_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg";
    private static final String LYRIC_URL = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg";
    private static final String PLAYLIST_URL = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_playlist_cp.fcg";
    private static final String ALBUM_URL = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_album_detail_cp.fcg";
    private static final String ARTIST_URL = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_singer_track_cp.fcg";
    private static final String PIC_URL = "https://y.gtimg.cn/music/photo_new/T002R300x300M000%s.jpg?max_age=2592000";

    /**
     * 设备标识：腾讯 vkey 接口要求 8 位数字 guid，10 位会返回 104009 invalidq
     */
    private static final String GUID = String.valueOf(
            10_000_000L + (long) (Math.random() * 90_000_000L));

    /**
     * vkey 申请失败（风控限流）时的重试次数
     */
    private static final int VKEY_MAX_RETRY = 3;

    /**
     * 音质档位：{文件大小字段, 码率, 文件名前缀, 扩展名}
     */
    private static final String[][] QUALITY_MAP = {
            {"size_flac", "999", "F000", "flac"},
            {"size_320mp3", "320", "M800", "mp3"},
            {"size_192aac", "192", "C600", "m4a"},
            {"size_128mp3", "128", "M500", "mp3"},
            {"size_96aac", "96", "C400", "m4a"},
            {"size_48aac", "48", "C200", "m4a"},
            {"size_24aac", "24", "C100", "m4a"},
    };

    @Override
    public String source() {
        return SOURCE_TENCENT;
    }

    /**
     * QQ 音乐 Cookie 配置键
     *
     * <p>可填入自己 QQ 音乐账号的完整 Cookie（需包含 uin、qqmusic_key、psrf_qqaccess_token 等登录态）。
     * 配置后腾讯服务端会按该账号的会员权限校验 VIP 曲目的播放地址；
     * 留空则使用匿名访问，仅能获取免费曲目地址。</p>
     */
    private static final String CONFIG_KEY_COOKIE = "music_qq_cookie";

    /**
     * 匿名访问 Cookie（不含任何账号凭据）
     *
     * <p>腾讯接口在缺少 Cookie 时会直接返回风控页，
     * 这里使用一组不含登录凭据的匿名标识作为默认请求头，
     * 后台配置了真实 Cookie 时则优先使用配置值。</p>
     */
    private static final String DEFAULT_COOKIE = "pgv_pvi=22038528; pgv_si=s3156287488; "
            + "pgv_pvid=5535248600; yplayer_open=1; ts_last=y.qq.com/portal/player.html; "
            + "ts_uid=4847550686; yq_index=0; qqmusic_fromtag=66; player_exist=1";

    /**
     * Cookie 缓存，避免每次请求都查库（缓存 60 秒）
     */
    private volatile String cookieCache;
    private volatile long cookieExpireAt;

    @Autowired
    private ConfigService configService;

    /**
     * 读取后台配置的 QQ 音乐 Cookie
     *
     * @return Cookie 字符串，未配置时返回空串
     */
    private String cookie() {
        long now = System.currentTimeMillis();
        String cached = cookieCache;
        if (cached != null && now < cookieExpireAt) {
            return cached;
        }
        String value = "";
        try {
            value = configService.getConfigByKey(CONFIG_KEY_COOKIE, "");
        } catch (Exception e) {
            log.warn("读取 QQ 音乐 Cookie 配置失败: {}", e.getMessage());
        }
        cookieCache = value == null ? "" : value.trim();
        cookieExpireAt = now + 60_000L;
        return cookieCache;
    }

    /**
     * 解析 Cookie 中的 QQ 号，作为 vkey 的登录态标识
     *
     * <p>腾讯服务端按 uin 校验登录账号的会员权限，
     * 因此这里优先取 Cookie 中的 uin，取不到时退化为 0（匿名）。</p>
     */
    private String uin() {
        String cookie = cookie();
        if (StrUtil.isBlank(cookie)) {
            return "0";
        }
        int idx = cookie.indexOf("uin=");
        if (idx < 0) {
            return "0";
        }
        String rest = cookie.substring(idx + "uin=".length());
        int end = rest.indexOf(';');
        String value = (end < 0 ? rest : rest.substring(0, end)).trim();
        return value.matches("\\d+") ? value : "0";
    }

    /**
     * 实际用于请求的 Cookie
     *
     * <p>优先使用后台配置的登录态 Cookie，未配置时退回匿名标识，
     * 避免因缺少 Cookie 被腾讯接口直接风控。</p>
     */
    private String requestCookie() {
        String configured = cookie();
        return StrUtil.isNotBlank(configured) ? configured : DEFAULT_COOKIE;
    }

    /**
     * 腾讯音乐请求头
     */
    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Referer", "http://y.qq.com");
        String cookie = requestCookie();
        if (StrUtil.isNotBlank(cookie)) {
            headers.put("Cookie", cookie);
        }
        headers.put("User-Agent", "QQ%E9%9F%B3%E4%B9%90/54409 CFNetwork/901.1 Darwin/17.6.0 (x86_64)");
        headers.put("Accept", "*/*");
        headers.put("Accept-Language", "zh-CN,zh;q=0.8,gl;q=0.6,zh-TW;q=0.4");
        headers.put("Connection", "keep-alive");
        headers.put("Content-Type", "application/x-www-form-urlencoded");
        return headers;
    }

    /**
     * vkey 接口需要提交 JSON body
     */
    private Map<String, String> vkeyHeaders() {
        Map<String, String> headers = headers();
        headers.put("Content-Type", "application/json; charset=utf-8");
        return headers;
    }

    @Override
    public List<MusicVO> search(String keyword, Integer limit) {
        if (limit == null || limit <= 0) {
            limit = DEFAULT_LIMIT;
        }

        // 主通道：smartbox 目前仍返回标准 JSON，规避旧搜索接口的 HTTP 500/风控页
        List<MusicVO> songs = doSmartboxSearch(keyword, limit);
        if (songs.isEmpty()) {
            // 备通道：client_search_cp，配合 aggr / lossless / cr / new_json 参数
            songs = doSearch(SEARCH_URL_CLIENT, buildClientQuery(keyword, limit));
        }
        if (songs.isEmpty()) {
            // 备通道：老接口 search_for_qq_cp（不要传 aggr=1，否则分页/条数会失效）
            songs = doSearch(SEARCH_URL, buildSearchQuery(keyword, limit));
        }
        return songs;
    }

    /**
     * 执行 smartbox 搜索并转换为歌曲列表
     */
    private List<MusicVO> doSmartboxSearch(String keyword, int limit) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("format", "json");
        query.put("hostUin", 0);
        query.put("is_xml", 0);
        query.put("key", keyword);

        JSONObject result = getJson(SMARTBOX_URL, query, headers());
        JSONObject data = result.getJSONObject("data");
        JSONObject song = data == null ? null : data.getJSONObject("song");
        JSONArray list = song == null ? null : song.getJSONArray("itemlist");
        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }

        List<MusicVO> songs = new ArrayList<>();
        for (int i = 0; i < list.size() && songs.size() < limit; i++) {
            JSONObject item = list.getJSONObject(i);
            MusicVO vo = convertItem(item);
            if (vo == null) {
                continue;
            }
            // smartbox 的 singer 是字符串，而通用转换逻辑只处理歌手数组
            if (StrUtil.isBlank(vo.getArtist())) {
                vo.setArtist(item.getStr("singer"));
            }
            // smartbox 不返回专辑信息，补查详情以填充专辑名和封面
            try {
                MusicVO detail = song(vo.getId());
                if (detail != null) {
                    if (StrUtil.isBlank(vo.getArtist())) {
                        vo.setArtist(detail.getArtist());
                    }
                    if (StrUtil.isBlank(vo.getAlbum())) {
                        vo.setAlbum(detail.getAlbum());
                    }
                    if (StrUtil.isBlank(vo.getPic())) {
                        vo.setPic(detail.getPic());
                    }
                    if (vo.getVip() == null) {
                        vo.setVip(detail.getVip());
                    }
                }
            } catch (Exception e) {
                log.warn("[{}] smartbox 歌曲详情补全失败: mid={}", source(), vo.getId());
            }
            fillLrc(vo);
            songs.add(vo);
        }
        return songs;
    }

    /**
     * 新版搜索参数（client_search_cp）
     */
    private Map<String, Object> buildClientQuery(String keyword, int limit) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("format", "json");
        query.put("p", 1);
        query.put("n", limit);
        query.put("w", keyword);
        query.put("aggr", 1);
        query.put("lossless", 1);
        query.put("cr", 1);
        query.put("new_json", 1);
        return query;
    }

    /**
     * 老版搜索参数（search_for_qq_cp）
     */
    private Map<String, Object> buildSearchQuery(String keyword, int limit) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("format", "json");
        query.put("p", 1);
        query.put("n", limit);
        query.put("w", keyword);
        return query;
    }

    /**
     * 执行搜索并转换为歌曲列表
     */
    private List<MusicVO> doSearch(String url, Map<String, Object> query) {
        JSONObject result = getJson(url, query, headers());
        JSONObject data = result.getJSONObject("data");
        if (data == null) {
            return new ArrayList<>();
        }
        JSONObject song = data.getJSONObject("song");
        JSONArray list = song == null ? null : song.getJSONArray("list");
        if (list == null) {
            return new ArrayList<>();
        }

        List<MusicVO> songs = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            MusicVO vo = convertItem(list.getJSONObject(i));
            if (vo != null) {
                fillLrc(vo);
                songs.add(vo);
            }
        }
        return songs;
    }

    @Override
    public MusicVO song(String id) {
        if (StrUtil.isBlank(id)) {
            return null;
        }
        JSONObject result = getJson(SONG_URL, songQuery(id), headers());
        JSONObject data = firstSong(result);
        if (data == null) {
            return null;
        }
        MusicVO vo = convertItem(data);
        if (vo != null) {
            fillLrc(vo);
            // 详情接口中的试听文件标记同样是付费曲目的信号
            if (vo.getVip() == null) {
                JSONObject file = data.getJSONObject("file");
                Long sizeTry = file == null ? null : file.getLong("size_try");
                if (sizeTry != null) {
                    vo.setVip(sizeTry > 0);
                }
            }
        }
        return vo;
    }

    @Override
    public MusicUrlVO url(String id, Integer br) {
        MusicUrlVO vo = new MusicUrlVO();
        vo.setUrl("");
        vo.setSize(0L);
        vo.setBr(-1);

        if (StrUtil.isBlank(id)) {
            vo.setMessage("歌曲ID不能为空");
            return vo;
        }
        int targetBr = (br == null || br <= 0) ? 320 : br;

        // 第一步：取歌曲详情，拿到 media_mid 与各音质文件大小
        JSONObject detail = firstSong(getJson(SONG_URL, songQuery(id), headers()));
        if (detail == null) {
            vo.setMessage("未获取到歌曲信息");
            return vo;
        }
        JSONObject file = detail.getJSONObject("file");
        if (file == null) {
            vo.setMessage("未获取到歌曲媒体信息");
            return vo;
        }
        String mediaMid = file.getStr("media_mid");
        if (StrUtil.isBlank(mediaMid)) {
            vo.setMessage("未获取到歌曲媒体标识");
            return vo;
        }
        int songType = detail.getInt("type", 0);

        // VIP 判定：pay.play=1 表示播放需付费；size_try>0 表示存在试听文件（同样指向付费曲目）
        JSONObject pay = detail.getJSONObject("pay");
        boolean vip = pay != null && pay.getInt("pay_play", 0) == 1;
        Long sizeTry = file.getLong("size_try");
        if (sizeTry != null && sizeTry > 0) {
            vip = true;
        }
        vo.setVip(vip);
        String vipMessage = "该歌曲为 QQ 音乐 VIP 曲目，需绿钻会员账号才能播放"
                + (StrUtil.isBlank(cookie())
                ? "（可在后台「系统设置」配置 QQ 音乐 Cookie 后重试）"
                : "（当前配置的账号无该曲目的播放权限）");

        // 第二步：一次性申请所有档位的 vkey
        // 注意：songmid / filename / songtype 三个数组长度必须一致，
        // 否则服务端无法一一对应，会降级返回“试听版”vkey（result=101404）
        JSONArray songMids = JSONUtil.createArray();
        JSONArray filenames = JSONUtil.createArray();
        JSONArray songTypes = JSONUtil.createArray();
        for (String[] quality : QUALITY_MAP) {
            songMids.put(id);
            filenames.put(quality[2] + mediaMid + "." + quality[3]);
            songTypes.put(songType);
        }

        JSONObject param = JSONUtil.createObj()
                .set("guid", GUID)
                .set("songmid", songMids)
                .set("filename", filenames)
                .set("songtype", songTypes)
                .set("uin", uin())
                .set("loginflag", 1)
                .set("platform", "20");
        JSONObject payload = JSONUtil.createObj()
                .set("comm", JSONUtil.createObj()
                        .set("ct", 24)
                        .set("cv", 0))
                .set("req_0", JSONUtil.createObj()
                        .set("module", "vkey.GetVkeyServer")
                        .set("method", "CgiGetVkey")
                        .set("param", param));

        JSONObject data = requestVkey(payload.toString());
        if (data == null) {
            vo.setMessage("播放地址申请失败（平台风控限流，请稍后重试）");
            return vo;
        }
        JSONArray sip = data.getJSONArray("sip");
        JSONArray midurlinfo = data.getJSONArray("midurlinfo");
        if (sip == null || sip.isEmpty() || midurlinfo == null || midurlinfo.isEmpty()) {
            vo.setMessage(vip ? vipMessage : "暂未获取到播放地址，请稍后重试");
            return vo;
        }
        String sipPrefix = sip.getStr(0);

        // 第三步：挑选码率不超过目标值、且确实拿到了 vkey 的最高档
        for (int i = 0; i < QUALITY_MAP.length && i < midurlinfo.size(); i++) {
            String[] quality = QUALITY_MAP[i];
            int qualityBr = Integer.parseInt(quality[1]);
            if (qualityBr > targetBr) {
                continue;
            }
            Long size = file.getLong(quality[0]);
            if (size == null || size <= 0) {
                continue;
            }
            JSONObject info = midurlinfo.getJSONObject(i);
            if (info == null || StrUtil.isBlank(info.getStr("vkey"))) {
                // vkey 为空表示该档位需要购买或无版权
                continue;
            }
            String purl = info.getStr("purl");
            if (StrUtil.isBlank(purl)) {
                continue;
            }
            vo.setUrl(toHttps(sipPrefix + purl));
            vo.setSize(size);
            vo.setBr(qualityBr);
            return vo;
        }

        // 所有档位都没有拿到 vkey/purl：多为 VIP 付费曲目或无版权资源
        vo.setMessage(vip ? vipMessage : "暂未获取到播放地址，请稍后重试");
        return vo;
    }

    /**
     * 申请 vkey，遇到风控时退避重试
     *
     * @param body JSON 请求体
     * @return vkey 数据，失败返回 null
     */
    private JSONObject requestVkey(String body) {
        for (int attempt = 0; attempt < VKEY_MAX_RETRY; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(500L * attempt);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            JSONObject result = postJson(VKEY_URL, body, vkeyHeaders());
            JSONObject reqData = result.getJSONObject("req_0");
            if (reqData == null) {
                continue;
            }
            int code = reqData.getInt("code", 0);
            JSONObject data = reqData.getJSONObject("data");
            if (code == 0 && data != null) {
                return data;
            }
            log.warn("[{}] vkey 申请失败, code={}, 第 {} 次尝试", source(), code, attempt + 1);
        }
        return null;
    }

    @Override
    public MusicLyricVO lyric(String id) {
        MusicLyricVO vo = new MusicLyricVO();
        if (StrUtil.isBlank(id)) {
            return vo;
        }

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("songmid", id);
        query.put("g_tk", "5381");

        // 接口返回 MusicJsonCallback({...})，需要先剥掉外层包装
        String text = getText(LYRIC_URL, query, headers());
        if (StrUtil.isBlank(text)) {
            return vo;
        }
        int start = text.indexOf('(');
        int end = text.lastIndexOf(')');
        if (start < 0 || end <= start) {
            return vo;
        }

        JSONObject result = parseJson(text.substring(start + 1, end));
        String lyric = result.getStr("lyric");
        String trans = result.getStr("trans");
        if (StrUtil.isNotBlank(lyric)) {
            vo.setLyric(decodeHtmlEntities(decodeBase64(lyric)));
        }
        if (StrUtil.isNotBlank(trans)) {
            vo.setTlyric(decodeHtmlEntities(decodeBase64(trans)));
        }
        return vo;
    }

    @Override
    public List<MusicVO> playlist(String id) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("id", id);
        query.put("format", "json");
        query.put("newsong", 1);
        query.put("platform", "jqspaframe.json");

        JSONObject result = getJson(PLAYLIST_URL, query, headers());
        JSONObject data = result.getJSONObject("data");
        JSONArray cdlist = data == null ? null : data.getJSONArray("cdlist");
        if (cdlist == null || cdlist.isEmpty()) {
            return new ArrayList<>();
        }
        JSONObject cd = cdlist.getJSONObject(0);
        JSONArray songlist = cd == null ? null : cd.getJSONArray("songlist");
        return convertSongList(songlist);
    }

    @Override
    public List<MusicVO> album(String id) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("albummid", id);
        query.put("platform", "mac");
        query.put("format", "json");
        query.put("newsong", 1);

        JSONObject result = getJson(ALBUM_URL, query, headers());
        JSONObject data = result.getJSONObject("data");
        JSONArray songInfo = data == null ? null : data.getJSONArray("getSongInfo");
        return convertSongList(songInfo);
    }

    @Override
    public List<MusicVO> artist(String id, Integer limit) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("singermid", id);
        query.put("begin", 0);
        query.put("num", limit == null || limit <= 0 ? 50 : limit);
        query.put("order", "listen");
        query.put("platform", "mac");
        query.put("newsong", 1);

        JSONObject result = getJson(ARTIST_URL, query, headers());
        JSONObject data = result.getJSONObject("data");
        JSONArray list = data == null ? null : data.getJSONArray("list");
        return convertSongList(list);
    }

    /**
     * 歌曲详情查询参数
     */
    private Map<String, Object> songQuery(String id) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("songmid", id);
        query.put("platform", "yqq");
        query.put("format", "json");
        return query;
    }

    /**
     * 从歌曲详情响应中取出第一首歌曲
     *
     * <p>该接口的 data 为数组（部分场景返回对象，这里兼容两种情况）。</p>
     */
    private JSONObject firstSong(JSONObject result) {
        if (result == null) {
            return null;
        }
        Object data = result.get("data");
        if (data instanceof JSONArray) {
            JSONArray arr = (JSONArray) data;
            return arr.isEmpty() ? null : arr.getJSONObject(0);
        }
        if (data instanceof JSONObject) {
            return (JSONObject) data;
        }
        return null;
    }

    /**
     * 批量转换歌曲数组
     */
    private List<MusicVO> convertSongList(JSONArray list) {
        List<MusicVO> result = new ArrayList<>();
        if (list == null) {
            return result;
        }
        for (int i = 0; i < list.size(); i++) {
            MusicVO vo = convertItem(list.getJSONObject(i));
            if (vo != null) {
                fillLrc(vo);
                result.add(vo);
            }
        }
        return result;
    }

    /**
     * 腾讯歌曲结构转换
     *
     * <p>兼容两种字段格式：
     * 旧版（搜索接口） songmid / songname / albumname / albummid；
     * 新版（详情、歌单、专辑接口） mid / name / album.title / album.mid。</p>
     */
    private MusicVO convertItem(JSONObject item) {
        if (item == null) {
            return null;
        }

        String mid = item.getStr("songmid");
        if (StrUtil.isBlank(mid)) {
            mid = item.getStr("mid");
        }
        if (StrUtil.isBlank(mid)) {
            return null;
        }

        MusicVO vo = newSong();
        vo.setId(mid);

        // 歌曲名
        String name = item.getStr("songname");
        if (StrUtil.isBlank(name)) {
            name = item.getStr("name");
        }
        if (StrUtil.isBlank(name)) {
            name = item.getStr("title");
        }
        vo.setName(name);

        // 歌手：搜索详情返回数组，smartbox 返回字符串，需要分别处理
        Object singerValue = item.get("singer");
        if (singerValue instanceof JSONArray) {
            JSONArray singer = (JSONArray) singerValue;
            vo.setArtist(singer.stream()
                    .map(obj -> obj instanceof JSONObject ? ((JSONObject) obj).getStr("name") : String.valueOf(obj))
                    .filter(StrUtil::isNotBlank)
                    .collect(Collectors.joining(", ")));
        } else if (singerValue instanceof JSONObject) {
            vo.setArtist(((JSONObject) singerValue).getStr("name"));
        } else if (singerValue != null) {
            vo.setArtist(String.valueOf(singerValue));
        }

        // 专辑
        JSONObject album = item.getJSONObject("album");
        String albumName = item.getStr("albumname");
        String albumMid = item.getStr("albummid");
        if (album != null) {
            if (StrUtil.isNotBlank(album.getStr("title"))) {
                albumName = album.getStr("title");
            } else if (StrUtil.isNotBlank(album.getStr("name"))) {
                albumName = album.getStr("name");
            }
            if (StrUtil.isNotBlank(album.getStr("mid"))) {
                albumMid = album.getStr("mid");
            }
        }
        vo.setAlbum(albumName);

        // 封面（依赖专辑 mid）
        if (StrUtil.isNotBlank(albumMid)) {
            vo.setPic(String.format(PIC_URL, albumMid));
        }

        // VIP 标记：pay.play=1 表示播放需付费（部分列表接口不返回该字段，此时保持未知）
        JSONObject pay = item.getJSONObject("pay");
        if (pay != null) {
            vo.setVip(pay.getInt("pay_play", 0) == 1);
        } else {
            Long sizeTry = item.getLong("size_try");
            if (sizeTry != null) {
                vo.setVip(sizeTry > 0);
            }
        }

        return vo;
    }
}
