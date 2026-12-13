package com.rawchen.blog.service.music.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 酷狗音乐平台
 *
 * <p>参考 Meting 项目的 KugouProvider：
 * 搜索走 mobilecdn 开放接口，播放链接走「资源权限查询 + 资源追踪」两段式流程，
 * 歌词走 krcs 检索后下载 LRC。</p>
 *
 * @author RawChen
 */
@Slf4j
@Component
public class KugouMusicPlatform extends AbstractMusicPlatform {

    private static final String SEARCH_URL = "http://mobilecdn.kugou.com/api/v3/search/song";
    private static final String SONG_URL = "http://m.kugou.com/app/i/getSongInfo.php";
    private static final String SPECIAL_URL = "http://mobilecdn.kugou.com/api/v3/special/song";
    private static final String ALBUM_URL = "http://mobilecdn.kugou.com/api/v3/album/song";
    private static final String SINGER_URL = "http://mobilecdn.kugou.com/api/v3/singer/song";
    private static final String PRIVILEGE_URL = "http://media.store.kugou.com/v1/get_res_privilege";
    private static final String TRACK_URL = "http://trackercdn.kugou.com/i/v2/";
    private static final String LYRIC_SEARCH_URL = "http://krcs.kugou.com/search";
    private static final String LYRIC_DOWNLOAD_URL = "http://lyrics.kugou.com/download";

    /**
     * 酷狗签名播放地址接口（参考 Meting 1.6.3 的 KugouProvider）
     *
     * <p>需要登录态 Cookie（t / KugooID）才能通过，
     * 成功率与音质均优于通用的「权限查询 + 资源追踪」流程。</p>
     */
    private static final String SONGINFO_URL = "https://wwwapi.kugou.com/play/songinfo";

    /**
     * 签名盐值
     */
    private static final String SONGINFO_SALT = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt";

    /**
     * 酷狗音乐 Cookie 配置键
     *
     * <p>需包含登录态字段 t 与 KugooID（可选 uuid / dfid / mid）。</p>
     */
    private static final String CONFIG_KEY_COOKIE = "music_kugou_cookie";

    @Autowired
    private ConfigService configService;

    /**
     * Cookie 缓存，避免每次请求都查库（缓存 60 秒）
     */
    private volatile String cookieCache;
    private volatile long cookieExpireAt;

    @Override
    public String source() {
        return SOURCE_KUGOU;
    }

    /**
     * 酷狗移动端请求头
     */
    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", "IPhone-8990-searchSong");
        headers.put("UNI-UserAgent", "iOS11.4-Phone8990-1009-0-WiFi");
        return headers;
    }

    /**
     * 读取后台配置的酷狗音乐 Cookie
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
            log.warn("读取酷狗音乐 Cookie 配置失败: {}", e.getMessage());
        }
        cookieCache = value == null ? "" : value.trim();
        cookieExpireAt = now + 60_000L;
        return cookieCache;
    }

    /**
     * 解析 Cookie 为键值对
     */
    private Map<String, String> cookieMap() {
        Map<String, String> cookies = new LinkedHashMap<>();
        String raw = cookie();
        if (StrUtil.isBlank(raw)) {
            return cookies;
        }
        for (String pair : raw.split(";")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2) {
                cookies.put(parts[0].trim(), parts[1].trim());
            }
        }
        return cookies;
    }

    /**
     * 需要 JSON body 的请求头
     */
    private Map<String, String> jsonHeaders() {
        Map<String, String> headers = headers();
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "*/*");
        return headers;
    }

    @Override
    public List<MusicVO> search(String keyword, Integer limit) {
        if (limit == null || limit <= 0) {
            limit = DEFAULT_LIMIT;
        }

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("api_ver", 1);
        query.put("area_code", 1);
        query.put("correct", 1);
        query.put("pagesize", limit);
        query.put("plat", 2);
        query.put("tag", 1);
        query.put("sver", 5);
        query.put("showtype", 10);
        query.put("page", 1);
        query.put("keyword", keyword);
        query.put("version", 8990);

        JSONObject result = getJson(SEARCH_URL, query, headers());
        return convertList(result.getJSONObject("data"), "info");
    }

    @Override
    public MusicVO song(String id) {
        if (StrUtil.isBlank(id)) {
            return null;
        }

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("cmd", "playInfo");
        query.put("hash", id);
        query.put("from", "mkugou");

        JSONObject result = getJson(SONG_URL, query, headers());
        MusicVO vo = convertItem(result);
        if (vo != null) {
            fillLrc(vo);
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

        // 优先尝试签名接口（需配置酷狗登录 Cookie），拿到地址就直接返回
        MusicUrlVO signed = signedUrl(id, targetBr);
        if (signed != null) {
            return signed;
        }

        // 第一步：查询该 hash 下可用的资源（128k / 320k / flac ...）
        JSONArray resources = JSONUtil.createArray();
        resources.put(JSONUtil.createObj()
                .set("id", 0)
                .set("type", "audio")
                .set("hash", id));

        JSONObject body = JSONUtil.createObj()
                .set("relate", 1)
                .set("userid", "0")
                .set("vip", 0)
                .set("appid", 1000)
                .set("token", "")
                .set("behavior", "download")
                .set("area_code", "1")
                .set("clientver", "8990")
                .set("resource", resources);

        JSONObject result = postJson(PRIVILEGE_URL, body.toString(), jsonHeaders());
        JSONArray data = result.getJSONArray("data");
        if (data == null || data.isEmpty()) {
            vo.setMessage("未获取到播放权限信息");
            return vo;
        }

        JSONArray relateGoods = data.getJSONObject(0).getJSONArray("relate_goods");
        if (relateGoods == null || relateGoods.isEmpty()) {
            vo.setMessage("未找到可用的音频资源（可能为 VIP/付费曲目）");
            return vo;
        }

        // 第二步：在不超过目标码率的资源里挑码率最高的一档，换取真实播放地址
        MusicUrlVO best = null;
        int maxBr = 0;
        for (int i = 0; i < relateGoods.size(); i++) {
            JSONObject goods = relateGoods.getJSONObject(i);
            if (goods == null) {
                continue;
            }
            JSONObject info = goods.getJSONObject("info");
            int itemBr = info == null ? 0 : info.getInt("bitrate", 0);
            if (itemBr <= 0 || itemBr > targetBr || itemBr <= maxBr) {
                continue;
            }
            String hash = goods.getStr("hash");
            if (StrUtil.isBlank(hash)) {
                continue;
            }

            Map<String, Object> query = new LinkedHashMap<>();
            query.put("hash", hash);
            query.put("key", DigestUtil.md5Hex(hash + "kgcloudv2"));
            query.put("pid", 3);
            query.put("behavior", "play");
            query.put("cmd", 25);
            query.put("version", 8990);

            JSONObject track = getJson(TRACK_URL, query, headers());
            String audioUrl = extractTrackUrl(track);
            if (StrUtil.isBlank(audioUrl)) {
                // VIP / 无版权资源会返回 status=2 且不带 url
                continue;
            }

            maxBr = itemBr;
            best = new MusicUrlVO();
            best.setUrl(toHttps(audioUrl));
            best.setSize(track.getLong("fileSize", info == null ? 0L : info.getLong("filesize", 0L)));
            Integer bitRate = track.getInt("bitRate");
            best.setBr(bitRate != null && bitRate > 0 ? bitRate / 1000 : itemBr);
        }

        if (best != null) {
            return best;
        }
        // 所有档位都换不到真实地址：多为 VIP 付费曲目或无版权资源
        vo.setMessage("该歌曲为 VIP/付费曲目，暂无可用音源");
        return vo;
    }

    /**
     * 通过签名接口获取播放地址
     *
     * <p>参考 Meting 1.6.3 的 KugouProvider：使用登录态 Cookie 签名请求
     * {@code https://wwwapi.kugou.com/play/songinfo}，该接口在账号有权限时
     * 可直接返回播放地址与码率；未配置 Cookie 或无权限时返回 null，
     * 由调用方回退到通用的「权限查询 + 资源追踪」流程。</p>
     *
     * @param id       歌曲 hash 或 encode_album_audio_id
     * @param targetBr 目标码率
     * @return 播放地址，未配置 Cookie 或取不到时返回 null
     */
    private MusicUrlVO signedUrl(String id, int targetBr) {
        Map<String, String> cookies = cookieMap();
        String token = cookies.get("t");
        String userId = cookies.get("KugooID");
        if (StrUtil.isBlank(token) || StrUtil.isBlank(userId)) {
            return null;
        }

        String mid = StrUtil.blankToDefault(cookies.get("mid"), cookies.getOrDefault("kg_mid", ""));
        boolean byHash = id.matches("(?i)^[0-9a-f]{32}$");
        JSONObject data = requestSongInfo(byHash ? "hash" : "encode_album_audio_id", id,
                cookies, mid, token, userId);
        MusicUrlVO vo = buildSignedUrl(data, targetBr);
        if (vo == null && byHash && data != null) {
            // hash 查询无结果时，改用 encode_album_audio_id 再查一次
            String encodeId = data.getStr("encode_album_audio_id");
            if (StrUtil.isNotBlank(encodeId)) {
                JSONObject retry = requestSongInfo("encode_album_audio_id", encodeId,
                        cookies, mid, token, userId);
                vo = buildSignedUrl(retry, targetBr);
            }
        }
        if (vo != null) {
            log.info("[{}] 签名接口获取地址成功: {}", source(), id);
        }
        return vo;
    }

    /**
     * 请求签名播放信息接口
     *
     * @param field 查询字段：hash 或 encode_album_audio_id
     * @param id    歌曲标识
     * @return data 节点，失败返回 null
     */
    private JSONObject requestSongInfo(String field, String id, Map<String, String> cookies,
                                       String mid, String token, String userId) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("srcappid", "2919");
        params.put("clientver", "20000");
        params.put("clienttime", String.valueOf(System.currentTimeMillis()));
        params.put("mid", mid);
        params.put("uuid", StrUtil.blankToDefault(cookies.get("uuid"), mid));
        params.put("dfid", StrUtil.blankToDefault(cookies.get("dfid"), cookies.getOrDefault("kg_dfid", "")));
        params.put("appid", "1014");
        params.put("platid", "4");
        params.put(field, id);
        params.put("token", token);
        params.put("userid", userId);

        // 签名：参数按字典序排序后拼接，盐值包在两端
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            pairs.add(entry.getKey() + "=" + entry.getValue());
        }
        Collections.sort(pairs);
        params.put("signature", DigestUtil.md5Hex(SONGINFO_SALT + String.join("", pairs) + SONGINFO_SALT));

        JSONObject result = getJson(SONGINFO_URL, params, headers());
        return result.getJSONObject("data");
    }

    /**
     * 从签名接口响应中构造播放地址
     */
    private MusicUrlVO buildSignedUrl(JSONObject data, int targetBr) {
        if (data == null) {
            return null;
        }
        Integer bitrate = data.getInt("bitrate");
        if (bitrate == null || bitrate <= 0 || bitrate > targetBr) {
            return null;
        }
        String url = data.getStr("play_url");
        if (StrUtil.isBlank(url)) {
            url = data.getStr("play_backup_url");
        }
        if (StrUtil.isBlank(url)) {
            return null;
        }
        MusicUrlVO vo = new MusicUrlVO();
        vo.setUrl(toHttps(url));
        vo.setSize(data.getLong("filesize", 0L));
        vo.setBr(bitrate);
        return vo;
    }

    @Override
    public MusicLyricVO lyric(String id) {
        MusicLyricVO vo = new MusicLyricVO();
        if (StrUtil.isBlank(id)) {
            return vo;
        }

        // 第一步：检索歌词候选
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("keyword", "%20-%20");
        query.put("ver", 1);
        query.put("hash", id);
        query.put("client", "mobi");
        query.put("man", "yes");

        JSONObject result = getJson(LYRIC_SEARCH_URL, query, headers());
        JSONArray candidates = result.getJSONArray("candidates");
        if (candidates == null || candidates.isEmpty()) {
            return vo;
        }

        // 第二步：下载 LRC（内容为 base64）
        JSONObject candidate = candidates.getJSONObject(0);
        Map<String, Object> downloadQuery = new LinkedHashMap<>();
        downloadQuery.put("charset", "utf8");
        downloadQuery.put("accesskey", candidate.getStr("accesskey"));
        downloadQuery.put("id", candidate.getStr("id"));
        downloadQuery.put("client", "mobi");
        downloadQuery.put("fmt", "lrc");
        downloadQuery.put("ver", 1);

        JSONObject download = getJson(LYRIC_DOWNLOAD_URL, downloadQuery, headers());
        vo.setLyric(decodeBase64(download.getStr("content")));
        return vo;
    }

    @Override
    public List<MusicVO> playlist(String id) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("specialid", id);
        query.put("area_code", 1);
        query.put("page", 1);
        query.put("plat", 2);
        query.put("pagesize", -1);
        query.put("version", 8990);

        JSONObject result = getJson(SPECIAL_URL, query, headers());
        return convertList(result.getJSONObject("data"), "info");
    }

    @Override
    public List<MusicVO> album(String id) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("albumid", id);
        query.put("area_code", 1);
        query.put("plat", 2);
        query.put("page", 1);
        query.put("pagesize", -1);
        query.put("version", 8990);

        JSONObject result = getJson(ALBUM_URL, query, headers());
        return convertList(result.getJSONObject("data"), "info");
    }

    @Override
    public List<MusicVO> artist(String id, Integer limit) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("singerid", id);
        query.put("area_code", 1);
        query.put("page", 1);
        query.put("plat", 0);
        query.put("pagesize", limit == null || limit <= 0 ? 50 : limit);
        query.put("version", 8990);

        JSONObject result = getJson(SINGER_URL, query, headers());
        return convertList(result.getJSONObject("data"), "info");
    }

    /**
     * 解析 data.info 结构的歌曲数组
     */
    private List<MusicVO> convertList(JSONObject data, String key) {
        List<MusicVO> list = new ArrayList<>();
        if (data == null) {
            return list;
        }
        JSONArray items = data.getJSONArray(key);
        if (items == null) {
            return list;
        }
        for (int i = 0; i < items.size(); i++) {
            MusicVO vo = convertItem(items.getJSONObject(i));
            if (vo != null) {
                fillLrc(vo);
                list.add(vo);
            }
        }
        return list;
    }

    /**
     * 酷狗歌曲结构转换
     *
     * <p>不同接口返回的字段略有差异：
     * 搜索接口有 songname / singername，歌单与专辑接口只有 filename（歌手 - 歌名）。</p>
     */
    private MusicVO convertItem(JSONObject item) {
        if (item == null) {
            return null;
        }
        String hash = item.getStr("hash");
        if (StrUtil.isBlank(hash)) {
            return null;
        }

        MusicVO vo = newSong();
        vo.setId(hash);

        String filename = item.getStr("filename");
        String songName = item.getStr("songname");
        if (StrUtil.isBlank(songName)) {
            // 歌曲详情接口返回的是 songName
            songName = item.getStr("songName");
        }
        String singername = item.getStr("singername");

        // 歌手
        JSONArray authors = item.getJSONArray("authors");
        if (authors != null && !authors.isEmpty()) {
            vo.setArtist(authors.stream()
                    .map(obj -> obj instanceof JSONObject ? ((JSONObject) obj).getStr("author_name") : "")
                    .filter(StrUtil::isNotBlank)
                    .collect(Collectors.joining(", ")));
        } else if (StrUtil.isNotBlank(singername)) {
            vo.setArtist(singername.replace("、", ", "));
        } else if (StrUtil.isNotBlank(item.getStr("author_name"))) {
            vo.setArtist(item.getStr("author_name"));
        }

        // 歌曲名
        if (StrUtil.isNotBlank(songName)) {
            vo.setName(songName);
        } else if (StrUtil.isNotBlank(filename)) {
            int idx = filename.indexOf(" - ");
            vo.setName(idx > 0 ? filename.substring(idx + 3).trim() : filename);
        }
        if (StrUtil.isBlank(vo.getArtist()) && StrUtil.isNotBlank(filename)) {
            int idx = filename.indexOf(" - ");
            if (idx > 0) {
                vo.setArtist(filename.substring(0, idx).trim().replace("、", ", "));
            }
        }

        // 专辑
        vo.setAlbum(item.getStr("album_name"));

        // 封面
        vo.setPic(toHttps(extractCover(item)));

        // VIP 标记：详情接口的 privilege 字段非 0 即为付费曲目（免费曲目为 0）
        Integer privilege = item.getInt("privilege");
        if (privilege != null) {
            vo.setVip(privilege > 0);
        } else {
            Integer payType = item.getInt("pay_type");
            if (payType != null) {
                vo.setVip(payType > 0);
            }
        }

        return vo;
    }

    /**
     * 提取封面地址
     *
     * <p>酷狗封面地址中的 {size} 为尺寸占位符，统一替换为 400。</p>
     */
    private String extractCover(JSONObject item) {
        JSONObject transParam = item.getJSONObject("trans_param");
        if (transParam != null) {
            String unionCover = transParam.getStr("union_cover");
            if (StrUtil.isNotBlank(unionCover)) {
                return unionCover.replace("{size}", "400");
            }
        }
        String albumImg = item.getStr("album_img");
        if (StrUtil.isNotBlank(albumImg)) {
            return albumImg.replace("{size}", "400");
        }
        String imgUrl = item.getStr("imgUrl");
        if (StrUtil.isNotBlank(imgUrl)) {
            return imgUrl.replace("{size}", "400");
        }
        return null;
    }

    /**
     * 从资源追踪结果中取出播放地址
     */
    private String extractTrackUrl(JSONObject track) {
        if (track == null) {
            return null;
        }
        Object urlObj = track.get("url");
        if (urlObj instanceof JSONArray) {
            JSONArray arr = (JSONArray) urlObj;
            return arr.isEmpty() ? null : arr.getStr(0);
        }
        return track.getStr("url");
    }
}
