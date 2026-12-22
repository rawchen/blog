import request from '../utils/request'

// 前台接口
export function getArticleList(data) {
  // silentCode: 400 参数非法时不弹出全局错误提示
  return request({ url: '/article/article-list', method: 'post', data, silentCode: 400 })
}

export function getArticleDetail(id, password) {
  // silent: 文章不存在时由页面渲染 404，不弹出全局错误提示
  return request({ url: `/article/detail/${id}`, method: 'get', params: { password }, silent: true })
}

export function getArticleBySlug(slug) {
  return request({ url: `/article/slug/${slug}`, method: 'get', silent: true })
}

export function incrementViewCount(id) {
  return request({ url: `/article/view/${id}`, method: 'post' })
}

export function incrementLikeCount(id) {
  return request({ url: `/article/like/${id}`, method: 'post' })
}

// 搜索文章
export function searchArticles(params) {
  return request({ url: '/article/search', method: 'get', params })
}

// 时间线归档
export function getArticleTimeline(params) {
  return request({ url: '/article/timeline', method: 'get', params })
}

// 归档列表（轻量级）
export function getArchiveList() {
  return request({ url: '/article/archive', method: 'get' })
}

// 随机文章
export function getRandomArticles(params) {
  return request({ url: '/article/random', method: 'get', params })
}

// 推荐文章
export function getRecommendArticles(params) {
  return request({ url: '/article/recommend', method: 'get', params })
}

// 相关文章(根据标签)
export function getRelatedArticles(id, params) {
  return request({ url: `/article/${id}/related`, method: 'get', params })
}

// 最新文章
export function getRecentArticles(data) {
  return request({ url: '/article/latest-article', method: 'post', data })
}

// 后台接口
export function getArticleListAdmin(params) {
  return request({ url: '/article/admin/list', method: 'get', params })
}

export function getArticleById(id) {
  return request({ url: `/article/admin/${id}`, method: 'get' })
}

export function createArticle(data) {
  return request({ url: '/article/admin', method: 'post', data })
}

export function updateArticle(data) {
  return request({ url: '/article/admin', method: 'put', data })
}

export function deleteArticle(id) {
  return request({ url: `/article/admin/${id}`, method: 'delete' })
}

export function batchDeleteArticles(ids) {
  return request({ url: '/article/admin/batch-delete', method: 'post', data: { ids } })
}

// 草稿保存
export function saveDraft(data) {
  return request({ url: '/article/admin/draft', method: 'post', data })
}

export function getDraft(articleId) {
  return request({ url: `/article/admin/draft/${articleId}`, method: 'get' })
}

// 版本历史
export function getArticleVersions(id) {
  return request({ url: `/article/admin/${id}/versions`, method: 'get' })
}

export function restoreArticleVersion(articleId, versionId) {
  return request({ url: `/article/admin/${articleId}/restore/${versionId}`, method: 'post' })
}

// 上传文章图片
export function uploadArticleImage(file) {
  const formData = new FormData()
  formData.append('file', file)
  return request({
    url: '/article/admin/upload-image',
    method: 'post',
    data: formData,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

// AI生成文章摘要
export function generateSummary(content) {
  return request({ url: '/article/admin/ai/summary', method: 'post', data: { content } })
}

// AI生成封面图（图像生成耗时较长，超时放宽到5分钟）
// silent: 失败信息由页面统一提示，避免弹出两次错误提示
export function generateCover(data) {
  return request({ url: '/article/admin/ai/cover', method: 'post', data, timeout: 300000, silent: true })
}

// AI生成候选标题（模型带思维链，耗时较长，超时放宽到3分钟）
// silent: 失败信息由页面统一提示，避免弹出两次错误提示
export function generateTitles(data) {
  return request({ url: '/article/admin/ai/titles', method: 'post', data, timeout: 180000, silent: true })
}

// 更新文章置顶状态
export function updateTopStatus(id, isTop) {
  return request({ url: `/article/admin/${id}/top`, method: 'put', params: { isTop } })
}

// 更新文章推荐状态
export function updateRecommendStatus(id, isRecommend) {
  return request({ url: `/article/admin/${id}/recommend`, method: 'put', params: { isRecommend } })
}

// ========== 独立页面接口 ==========

// 前台获取独立页面列表（用于导航）
export function getPageList() {
  return request({ url: '/article/pages', method: 'get' })
}

// 前台根据别名获取独立页面详情
export function getPageBySlug(slug) {
  return request({ url: `/article/page/${slug}`, method: 'get', silent: true })
}

// 后台获取独立页面列表
export function getPageListAdmin(params) {
  return request({ url: '/article/admin/pages', method: 'get', params })
}

// 后台创建独立页面
export function createPage(data) {
  return request({ url: '/article/admin/pages', method: 'post', data })
}

// 后台更新独立页面
export function updatePage(data) {
  return request({ url: '/article/admin/pages', method: 'put', data })
}

// 后台删除独立页面
export function deletePage(id) {
  return request({ url: `/article/admin/pages/${id}`, method: 'delete' })
}

// 更新独立页面状态
export function updatePageStatus(id, status) {
  return request({ url: `/article/admin/pages/${id}/status`, method: 'put', params: { status } })
}

// 更新独立页面允许评论
export function updatePageAllowComment(id, allowComment) {
  return request({ url: `/article/admin/pages/${id}/allow-comment`, method: 'put', params: { allowComment } })
}
