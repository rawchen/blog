import request from '../utils/request'

/**
 * 音乐相关接口（支持网易云 / 酷狗 / QQ音乐）
 *
 * 说明：
 * - /api/music/search、/api/music/url、/api/music/playlist 等返回统一的 R 信封（{ code, data, message }）
 * - /api/music/meting 兼容 Meting 原始格式，不走 R 信封，因此单独用 fetch
 * - 所有接口通过 source 参数区分平台，默认 netease
 */

/** 可选音源 */
export const MUSIC_SOURCES = [
  { value: 'netease', label: '网易云音乐', short: '网易云' },
  { value: 'kugou', label: '酷狗音乐', short: '酷狗' },
  { value: 'tencent', label: 'QQ音乐', short: 'QQ音乐' }
]

/** 默认音源 */
export const DEFAULT_MUSIC_SOURCE = 'netease'

/**
 * 获取音源标签
 * @param {string} source 音源标识
 * @returns {string} 音源名称
 */
export function getSourceLabel(source) {
  const matched = MUSIC_SOURCES.find(item => item.value === source)
  return matched ? matched.label : '网易云音乐'
}

// 搜索歌曲
export function searchMusic(keyword, limit = 30, source = DEFAULT_MUSIC_SOURCE) {
  return request({
    url: '/music/search',
    method: 'get',
    params: { keyword, limit, source }
  })
}

// 获取歌曲播放链接
export function getMusicUrl(id, br = 320, source = DEFAULT_MUSIC_SOURCE) {
  return request({
    url: `/music/url/${id}`,
    method: 'get',
    params: { br, source }
  })
}

// 获取歌单歌曲列表
export function getMusicPlaylist(id, source = DEFAULT_MUSIC_SOURCE) {
  return request({
    url: `/music/playlist/${id}`,
    method: 'get',
    params: { source }
  })
}

// 获取歌曲详情
export function getMusicSong(id, source = DEFAULT_MUSIC_SOURCE) {
  return request({
    url: `/music/song/${id}`,
    method: 'get',
    params: { source }
  })
}

/**
 * Meting 兼容接口（返回原始格式，不带 R 信封）
 * @param {string} type song | playlist | album | artist
 * @param {string} id 资源ID
 * @param {string} source 音源标识
 */
export async function getMeting(type, id, source = DEFAULT_MUSIC_SOURCE) {
  const params = new URLSearchParams({
    type: type,
    id: id,
    source: source
  })
  const response = await fetch(`/api/music/meting?${params.toString()}`)
  if (!response.ok) {
    throw new Error('加载音乐失败')
  }
  const data = await response.json()
  if (!data || (Array.isArray(data) && data.length === 0)) {
    throw new Error('未找到音乐')
  }
  return Array.isArray(data) ? data : [data]
}

/**
 * 生成歌曲下载地址（服务端代理转发，跨域也能正常下载）
 * @param {string} id 歌曲ID
 * @param {string} name 文件名（不含扩展名）
 * @param {number} br 码率
 * @param {string} source 音源标识
 */
export function buildMusicDownloadUrl(id, name = '', br = 320, source = DEFAULT_MUSIC_SOURCE) {
  const params = new URLSearchParams({ br: String(br), source: source })
  if (name) {
    params.append('name', name)
  }
  return `/api/music/download/${encodeURIComponent(id)}?${params.toString()}`
}
