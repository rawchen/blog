import request from '../utils/request'

// 分页查询订阅源
export function getRssFeedPage(params) {
  return request({ url: '/rss/admin/feed/page', method: 'get', params })
}

// 获取订阅源详情
export function getRssFeedDetail(id) {
  return request({ url: `/rss/admin/feed/${id}`, method: 'get' })
}

// 新增或更新订阅源
export function saveRssFeed(data) {
  // 新增时会同步抓取站点首页解析图标并转存OSS，耗时较长，放宽超时
  return request({ url: '/rss/admin/feed', method: 'post', data, timeout: 60000 })
}

// 删除订阅源
export function deleteRssFeed(id) {
  return request({ url: `/rss/admin/feed/${id}`, method: 'delete' })
}

// 更新订阅源状态
export function updateRssFeedStatus(id, status) {
  return request({ url: `/rss/admin/feed/${id}/status`, method: 'put', params: { status } })
}

// 立即抓取指定订阅源
export function refreshRssFeed(id) {
  return request({ url: `/rss/admin/feed/${id}/refresh`, method: 'post', timeout: 120000 })
}

// 立即刷新全部订阅源
export function refreshAllRssFeed() {
  return request({ url: '/rss/admin/refresh', method: 'post' })
}

// 重新解析订阅源站点图标
export function refreshRssFeedIcon(id) {
  return request({ url: `/rss/admin/feed/${id}/icon`, method: 'post', timeout: 60000 })
}

// 导入OPML订阅列表（文件）
export function importRssOpmlFile(file) {
  const formData = new FormData()
  formData.append('file', file)
  return request({
    url: '/rss/admin/import/opml',
    method: 'post',
    data: formData,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

// 导入OPML订阅列表（文本）
export function importRssOpmlText(content) {
  return request({
    url: '/rss/admin/import/opml/text',
    method: 'post',
    data: content,
    headers: { 'Content-Type': 'text/plain' }
  })
}

// 分页查询RSS条目
export function getRssItemPage(params) {
  return request({ url: '/rss/admin/item/page', method: 'get', params })
}

// 删除RSS条目
export function deleteRssItem(id) {
  return request({ url: `/rss/admin/item/${id}`, method: 'delete' })
}

// 获取RSS统计信息
export function getRssStat() {
  return request({ url: '/rss/admin/stat', method: 'get' })
}

// 获取RSS分组列表
export function getRssCategoryList() {
  return request({ url: '/rss/admin/category/list', method: 'get' })
}
