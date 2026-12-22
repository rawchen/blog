import React, { useState, useEffect, useRef } from 'react'
import { Form, Input, Select, Button, Card, message, Switch, Space, Tooltip, DatePicker, Popover, Radio, Modal, Divider, Tag } from 'antd'
import {
  RobotOutlined, DeleteOutlined, SettingOutlined, LinkOutlined, LoadingOutlined, PlusOutlined
} from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import dayjs from 'dayjs'
import { getArticleById, createArticle, updateArticle, generateSummary, generateCover, generateTitles } from '../../../api/article'
import { getCategoryList } from '../../../api/category'
import { getTagList } from '../../../api/tag'
import { getStsToken } from '../../../api/oss'
import MarkdownEditor from '../../../components/MarkdownEditor'
import './Edit.css'

const { TextArea } = Input
const { Option } = Select

// 草稿存储key
const DRAFT_KEY_PREFIX = 'article_draft_'

// AI候选标题风格映射
const TITLE_STYLE_MAP = {
  clickbait: { label: '标题党·藏锋', color: 'magenta' },
  plain: { label: '平易近人', color: 'blue' },
  realistic: { label: '真实感', color: 'green' }
}

// 动态导入 ali-oss
let OSS = null
const loadOSS = async () => {
  if (!OSS) {
    const module = await import('ali-oss')
    OSS = module.default
  }
  return OSS
}

function ArticleEdit() {
  const [form] = Form.useForm()
  const [loading, setLoading] = useState(false)
  const [aiLoading, setAiLoading] = useState(false)
  const [categories, setCategories] = useState([])
  const [tags, setTags] = useState([])
  const [contentValue, setContentValue] = useState('')
  const [originalPublishTime, setOriginalPublishTime] = useState(null)
  const [draftInfo, setDraftInfo] = useState(null) // 草稿信息
  const [coverUploading, setCoverUploading] = useState(false) // 封面上传状态
  const [aiCoverVisible, setAiCoverVisible] = useState(false) // AI封面弹窗显示状态
  const [aiCoverLoading, setAiCoverLoading] = useState(false) // AI封面生成中
  const [aiCoverUrl, setAiCoverUrl] = useState('') // AI生成的封面地址
  const [aiCoverPrompt, setAiCoverPrompt] = useState('') // AI封面画面描述（可选）
  const [aiCoverWithTitle, setAiCoverWithTitle] = useState(false) // 是否在图片中渲染标题文本
  const [aiTitleVisible, setAiTitleVisible] = useState(false) // AI标题弹窗显示状态
  const [aiTitleLoading, setAiTitleLoading] = useState(false) // AI标题生成中
  const [aiTitleList, setAiTitleList] = useState([]) // AI生成的候选标题
  const navigate = useNavigate()
  const { id } = useParams()
  const isRemoteLoadedRef = useRef(false) // 标记远程数据是否已加载
  const draftCheckedRef = useRef(false) // 防止重复检查草稿
  const coverInputRef = useRef(null) // 封面图片input

  // 获取草稿存储key
  const getDraftKey = () => id ? `${DRAFT_KEY_PREFIX}edit_${id}` : `${DRAFT_KEY_PREFIX}new`

  // 保存草稿到localStorage
  const saveDraft = (currentValues) => {
    // 获取所有表单字段值（包括两个Form组件的字段）
    const formValues = form.getFieldsValue(true)
    const values = currentValues ? { ...formValues, ...currentValues } : formValues

    // 只有有内容时才保存
    if (!values.title && !values.content && !values.summary) return

    const draftData = {
      ...values,
      publishTime: values.publishTime?.format?.('YYYY-MM-DD HH:mm:ss'),
      savedAt: dayjs().format('YYYY-MM-DD HH:mm:ss'),
      isEdit: !!id
    }
    localStorage.setItem(getDraftKey(), JSON.stringify(draftData))
    setDraftInfo({ savedAt: draftData.savedAt })
  }

  // 加载草稿
  const loadDraft = () => {
    try {
      const draftStr = localStorage.getItem(getDraftKey())
      if (draftStr) {
        return JSON.parse(draftStr)
      }
    } catch (e) {
      console.error('加载草稿失败', e)
    }
    return null
  }

  // 清除草稿
  const clearDraft = () => {
    localStorage.removeItem(getDraftKey())
    setDraftInfo(null)
    message.success('草稿已清除')
  }

  // 恢复草稿
  const restoreDraft = (draft) => {
    if (!draft) return

    const formValues = { ...draft }
    // 移除非表单字段
    delete formValues.savedAt
    delete formValues.isEdit

    if (draft.publishTime) {
      formValues.publishTime = dayjs(draft.publishTime, 'YYYY-MM-DD HH:mm:ss')
    }
    if (draft.tagValues) {
      // 确保tagValues是字符串数组
      formValues.tagValues = draft.tagValues.map(String)
    }
    form.setFieldsValue(formValues)
    setContentValue(draft.content || '')
    message.success('草稿已恢复')
  }

  useEffect(() => {
    fetchCategories()
    fetchTags()
    if (id) {
      fetchArticle()
    } else {
      // 新建文章时：先检查草稿，没有草稿才清空表单
      if (!draftCheckedRef.current) {
        draftCheckedRef.current = true
        const draft = loadDraft()
        if (draft && (draft.title || draft.content || draft.summary)) {
          setDraftInfo({ savedAt: draft.savedAt })
          restoreDraft(draft)
        } else {
          form.resetFields()
          setContentValue('')
        }
      }
    }
    // 清理函数：当组件卸载或 id 变化时重置标记
    return () => {
      draftCheckedRef.current = false
      isRemoteLoadedRef.current = false
    }
  }, [id])

  // 编辑文章加载完成后检查是否有更新的草稿
  useEffect(() => {
    if (id && isRemoteLoadedRef.current) {
      checkDraftAfterRemoteLoad()
    }
  }, [isRemoteLoadedRef.current])

  // 检查并恢复草稿（新建文章）
  const checkAndRestoreDraft = () => {
    if (draftCheckedRef.current) return
    draftCheckedRef.current = true

    const draft = loadDraft()
    if (draft && (draft.title || draft.content || draft.summary)) {
      setDraftInfo({ savedAt: draft.savedAt })
      restoreDraft(draft)
    }
  }

  // 编辑文章时检查草稿是否比服务器版本新
  const checkDraftAfterRemoteLoad = () => {
    if (draftCheckedRef.current) return
    draftCheckedRef.current = true

    const draft = loadDraft()
    if (!draft || !draft.savedAt) return

    const draftTime = dayjs(draft.savedAt)
    const serverTime = originalPublishTime ? dayjs(originalPublishTime) : dayjs()

    // 如果草稿比服务器版本新（差距大于1分钟，避免刚保存的情况）
    if (draftTime.isAfter(serverTime.subtract(1, 'minute'))) {
      setDraftInfo({ savedAt: draft.savedAt })
      restoreDraft(draft)
    }
  }

  // 监听表单内容变化
  const handleValuesChange = (changedValues, allValues) => {
    if ('content' in changedValues) {
      setContentValue(changedValues.content || '')
    }
    // 内容变化时立即保存草稿，传入所有表单值
    saveDraft(allValues)
  }

  const fetchCategories = async () => {
    const res = await getCategoryList()
    setCategories(res.data)
    // 新建文章时，默认选择第一个分类
    if (!id && res.data && res.data.length > 0) {
      form.setFieldValue('categoryId', res.data[0].id)
    }
  }

  const fetchTags = async () => {
    const res = await getTagList()
    setTags(res.data)
  }

  const fetchArticle = async () => {
    setLoading(true)
    try {
      const res = await getArticleById(id)
      const data = {
        ...res.data,
        // 将数字类型转为布尔值供Switch组件使用
        isTop: res.data.isTop === 1,
        isRecommend: res.data.isRecommend === 1
      }
      form.setFieldsValue(data)
      setContentValue(res.data.content || '')
      // 编辑时将tagIds转为字符串数组供Select使用
      if (res.data.tagIds) {
        form.setFieldValue('tagValues', res.data.tagIds.map(String))
      }
      // 回写发布时间
      if (res.data.publishTime) {
        setOriginalPublishTime(res.data.publishTime)
        form.setFieldValue('publishTime', dayjs(res.data.publishTime, 'YYYY-MM-DD HH:mm:ss'))
      }
      isRemoteLoadedRef.current = true
    } finally {
      setLoading(false)
    }
  }

  // 获取站点配置
  const getSiteConfigCache = () => {
    try {
      const config = localStorage.getItem('site_config')
      if (config) {
        return JSON.parse(config)
      }
    } catch (e) {
      console.error('获取站点配置失败', e)
    }
    return { ossEnabled: true, ossStyleCover: '' }
  }

  // 上传封面图片到OSS
  const uploadCoverToOSS = async (file) => {
    try {
      const OSSClient = await loadOSS()
      const res = await getStsToken()
      const stsToken = res.data

      // 生成文件路径：blog/年/月/randomStr.ext
      const now = new Date()
      const year = now.getFullYear()
      const month = String(now.getMonth() + 1).padStart(2, '0')
      const dateFolder = `${year}/${month}`
      const randomStr = Math.random().toString(36).substring(2, 8)
      const fileExt = file.name.split('.').pop() || 'png'
      const objectKey = `${stsToken.uploadFolder || 'blog'}/${dateFolder}/${randomStr}.${fileExt}`

      const client = new OSSClient({
        region: stsToken.region,
        accessKeyId: stsToken.accessKeyId,
        accessKeySecret: stsToken.accessKeySecret,
        stsToken: stsToken.securityToken,
        bucket: stsToken.bucketName,
        secure: true
      })

      const result = await client.put(objectKey, file)

      // 返回文件URL
      let url
      if (stsToken.customDomain) {
        url = `https://${stsToken.customDomain}/${objectKey}`
      } else {
        url = result.url || `https://${stsToken.bucketName}.${stsToken.endpoint}/${objectKey}`
      }
      // 拼接OSS样式
      const siteConfig = getSiteConfigCache()
      if (siteConfig.ossStyleCover) {
        url = url + siteConfig.ossStyleCover
      }
      return url
    } catch (error) {
      console.error('上传封面图片失败:', error)
      throw error
    }
  }

  // 封面图片上传处理
  const handleCoverUpload = async (e) => {
    const file = e.target.files?.[0]
    if (!file) return

    if (!file.type.startsWith('image/')) {
      message.error('请选择图片文件')
      return
    }

    setCoverUploading(true)
    try {
      const url = await uploadCoverToOSS(file)
      form.setFieldValue('coverImage', url)
      message.success('封面图片上传成功')
    } catch (error) {
      message.error('上传失败: ' + (error.message || '请稍后重试'))
    } finally {
      setCoverUploading(false)
      e.target.value = '' // 重置input
    }
  }

  // 打开AI生成封面弹窗
  const handleOpenAiCover = () => {
    setAiCoverUrl('')
    setAiCoverVisible(true)
  }

  // 关闭AI生成封面弹窗
  const handleCloseAiCover = () => {
    if (aiCoverLoading) return
    setAiCoverVisible(false)
  }

  // AI生成封面图（生成后自动上传OSS，返回可直接使用的地址）
  const handleGenerateAiCover = async () => {
    const title = form.getFieldValue('title') || ''
    const content = form.getFieldValue('content') || ''

    if (!aiCoverPrompt.trim() && !content.trim()) {
      message.warning('请先填写文章内容或填写画面描述')
      return
    }

    setAiCoverLoading(true)
    try {
      const res = await generateCover({
        title,
        content,
        prompt: aiCoverPrompt.trim(),
        withTitle: aiCoverWithTitle
      })
      if (res.data) {
        setAiCoverUrl(res.data)
        message.success('封面图生成成功')
      }
    } catch (error) {
      message.error('封面图生成失败: ' + (error.message || '请稍后重试'))
    } finally {
      setAiCoverLoading(false)
    }
  }

  // 应用AI生成的封面图
  const handleApplyAiCover = () => {
    if (!aiCoverUrl) {
      message.warning('请先生成封面图')
      return
    }
    form.setFieldValue('coverImage', aiCoverUrl)
    setAiCoverVisible(false)
    message.success('封面图已应用')
  }

  // 分离标签值为已有标签ID和新标签名称
  const parseTagValues = (tagValues) => {
    if (!tagValues || tagValues.length === 0) {
      return { tagIds: [], newTags: [] }
    }
    const tagIds = []
    const newTags = []
    const existingTagIds = tags.map(t => String(t.id))

    tagValues.forEach(v => {
      if (existingTagIds.includes(v)) {
        tagIds.push(Number(v))
      } else {
        newTags.push(v)
      }
    })
    return { tagIds, newTags }
  }

  const handleSubmit = async () => {
    try {
      const values = await form.validateFields()
      setLoading(true)

      // 处理标签数据
      const { tagIds, newTags } = parseTagValues(values.tagValues)
      const submitData = { ...values, tagIds, newTags, id }
      delete submitData.tagValues

      // 处理发布时间
      if (values.publishTime) {
        submitData.publishTime = values.publishTime.format('YYYY-MM-DD HH:mm:ss')
      } else {
        // 如果为空，编辑时使用上次发布时间，新增时使用当前时间
        submitData.publishTime = id && originalPublishTime ? originalPublishTime : dayjs().format('YYYY-MM-DD HH:mm:ss')
      }

      if (id) {
        await updateArticle(submitData)
        message.success('更新成功')
      } else {
        await createArticle(submitData)
        message.success('创建成功')
      }

      // 成功后清除草稿
      clearDraft()
      navigate('/admin/article/list')
    } catch (error) {
      // error handled
    } finally {
      setLoading(false)
    }
  }

  const handleAiSummary = async () => {
    const content = form.getFieldValue('content')
    if (!content || content.trim() === '') {
      message.warning('请先填写文章内容')
      return
    }

    setAiLoading(true)
    try {
      const res = await generateSummary(content)
      if (res.data) {
        form.setFieldValue('summary', res.data)
        message.success('AI摘要生成成功')
      }
    } catch (error) {
      message.error('AI摘要生成失败: ' + (error.message || '请稍后重试'))
    } finally {
      setAiLoading(false)
    }
  }

  // 打开AI标题弹窗（不立即生成，由用户在弹窗内点击「生成标题」触发）
  const handleOpenAiTitles = () => {
    setAiTitleVisible(true)
  }

  // 关闭AI标题弹窗
  const handleCloseAiTitles = () => {
    if (aiTitleLoading) return
    setAiTitleVisible(false)
  }

  // AI根据文章内容生成10条候选标题
  const handleGenerateTitles = async () => {
    const title = form.getFieldValue('title') || ''
    const content = form.getFieldValue('content') || ''

    if (!title.trim() && !content.trim()) {
      message.warning('请先填写文章标题或正文内容')
      return
    }

    setAiTitleLoading(true)
    try {
      const res = await generateTitles({ title, content })
      setAiTitleList(res.data || [])
      message.success('AI标题生成成功')
    } catch (error) {
      message.error('AI标题生成失败: ' + (error.message || '请稍后重试'))
    } finally {
      setAiTitleLoading(false)
    }
  }

  // 应用选中的候选标题
  const handleApplyAiTitle = (item) => {
    if (!item || !item.title) return
    form.setFieldValue('title', item.title)
    saveDraft()
    setAiTitleVisible(false)
    message.success('标题已应用')
  }

  // 渲染某一长度的候选标题分组
  const renderTitleGroup = (lengthType) => {
    const group = aiTitleList.filter(item => (item.lengthType || 'short') === lengthType)
    if (!group.length) return null
    return (
      <div style={{ marginBottom: 16 }}>
        <div className="ai-title-group-title">
          <span>{lengthType === 'short' ? '短标题（不超过14字）' : '长标题（20-32字）'}</span>
          <span className="ai-title-group-count">{group.length} 条</span>
        </div>
        {group.map((item, index) => {
          const styleInfo = TITLE_STYLE_MAP[item.style] || TITLE_STYLE_MAP.plain
          return (
            <div
              className="ai-title-item"
              key={`${lengthType}-${index}`}
              onClick={() => handleApplyAiTitle(item)}
            >
              <span className="ai-title-item-text">{item.title}</span>
              <Space size={6} style={{ flexShrink: 0 }}>
                <Tag color={styleInfo.color} style={{ marginInlineEnd: 0 }}>{styleInfo.label}</Tag>
                <Button
                  type="link"
                  size="small"
                  style={{ padding: 0 }}
                  onClick={(e) => {
                    e.stopPropagation()
                    handleApplyAiTitle(item)
                  }}
                >
                  使用
                </Button>
              </Space>
            </div>
          )
        })}
      </div>
    )
  }

  return (
    <div className="article-edit-container">
      <div className="article-edit-main">
        <Card className="article-edit-card">
          <Form form={form} layout="vertical" onValuesChange={handleValuesChange}>
            <div style={{ display: 'flex', gap: 12 }}>
              <Form.Item name="title" rules={[{ required: true, message: '请输入标题' }]} style={{ flex: 7, marginBottom: 24 }}>
                <Input placeholder="标题" size="large"
                       style={{ borderRadius: 5 }}
                       addonAfter={
                         <Tooltip title="AI根据文章内容生成10条候选标题">
                           <Button
                             type="link"
                             size="small"
                             style={{ padding: '0 4px', height: 'auto', fontSize: 14, fontWeight: 600 }}
                             icon={<RobotOutlined />}
                             onClick={handleOpenAiTitles}
                           >
                             AI
                           </Button>
                         </Tooltip>
                       }
                />
              </Form.Item>
              <Form.Item style={{ flex: 3, marginBottom: 24 }}>
                <div style={{
                  height: 40,
                  display: 'flex',
                  alignItems: 'center',
                  padding: '0 12px',
                  background: '#f5f5f5',
                  borderRadius: 6,
                  fontSize: 14,
                  fontWeight: 800,
                  color: id ? '#1890ff' : '#8c8c8c',
                  cursor: id ? 'pointer' : 'default',
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                  whiteSpace: 'nowrap'
                }}
                onClick={() => {
                  if (id) {
                    const protocol = window.location.protocol
                    const host = window.location.host
                    window.open(`${protocol}//${host}/${id}`, '_blank')
                  }
                }}
                >
                  <LinkOutlined style={{ marginRight: 6, flexShrink: 0 }} />
                  <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {window.location.host}/{id || '{id}'}
                  </span>
                </div>
              </Form.Item>
            </div>

            <Form.Item name="content" className="content-editor-item">
              <MarkdownEditor placeholder="请输入Markdown内容，支持粘贴图片自动上传" />
            </Form.Item>
          </Form>
        </Card>
      </div>

      <div className="article-edit-sidebar">
        {/* 草稿状态提示 */}
        {draftInfo && (
          <Card size="small" className="sidebar-card draft-info-card">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: 12, color: '#8c8c8c' }}>
                自动保存于 {draftInfo.savedAt}
              </span>
              <Tooltip title="清除本地草稿">
                <Button
                  type="text"
                  size="small"
                  icon={<DeleteOutlined />}
                  onClick={clearDraft}
                  danger
                />
              </Tooltip>
            </div>
          </Card>
        )}

        <Card title="发布设置" className="sidebar-card">
          <Form form={form} layout="vertical" onValuesChange={handleValuesChange}>
            <Form.Item
              label="发布时间"
              name="publishTime"
              rules={[{ required: true, message: '请选择发布时间' }]}
              initialValue={dayjs()}
            >
              <DatePicker
                showTime
                format="YYYY-MM-DD HH:mm:ss"
                placeholder="请选择发布时间"
                style={{ width: '100%' }}
                allowClear={false}
              />
            </Form.Item>

            <Form.Item label="分类" name="categoryId" rules={[{ required: true, message: '请选择分类' }]}>
              <Select placeholder="请选择分类">
                {categories.map(item => (
                  <Option key={item.id} value={item.id}>{item.categoryName}</Option>
                ))}
              </Select>
            </Form.Item>

            <Form.Item label="标签" name="tagValues">
              <Select mode="tags" placeholder="请选择或输入标签（回车创建新标签）">
                {tags.map(item => (
                  <Option key={item.id} value={String(item.id)}>{item.tagName}</Option>
                ))}
              </Select>
            </Form.Item>

            <Form.Item label="封面" name="coverImage">
              <Input
                placeholder="请输入封面图片URL或点击右侧上传"
                addonAfter={
                  <Space size={0} style={{ display: 'inline-flex', alignItems: 'center' }}>
                    <Tooltip title="AI生成封面图">
                      <Button
                        type="link"
                        size="small"
                        style={{ padding: '0 6px 0 0px', height: 'auto', fontSize: 15 }}
                        onClick={handleOpenAiCover}
                      >
                        AI
                      </Button>
                    </Tooltip>
                    <Divider type="vertical" style={{ margin: '0 8px 0 2px', height: 14, borderColor: '#d9d9d9' }} />
                    <Tooltip title="上传封面图片">
                      {coverUploading ? (
                        <LoadingOutlined style={{ cursor: 'wait' }} />
                      ) : (
                          <PlusOutlined
                          style={{ cursor: 'pointer' }}
                          onClick={() => coverInputRef.current?.click()}
                        />
                      )}
                    </Tooltip>
                  </Space>
                }
              />
            </Form.Item>
            <input
              ref={coverInputRef}
              type="file"
              accept="image/*"
              style={{ display: 'none' }}
              onChange={handleCoverUpload}
            />

            <Form.Item label="摘要" name="summary">
              <TextArea rows={2} placeholder="请输入摘要（可选）" />
            </Form.Item>

            <Form.Item>
              <Tooltip title={contentValue ? '根据文章内容自动生成摘要' : '请先填写文章内容'}>
                <Button
                  icon={<RobotOutlined />}
                  onClick={handleAiSummary}
                  loading={aiLoading}
                  disabled={!contentValue || contentValue.trim() === ''}
                  block
                >
                  AI生成摘要
                </Button>
              </Tooltip>
            </Form.Item>

            <Form.Item>
              <Space>
                <Form.Item name="isTop" valuePropName="checked" noStyle>
                  <Switch />
                </Form.Item>
                <span>置顶</span>
                <Form.Item name="isRecommend" valuePropName="checked" noStyle>
                  <Switch />
                </Form.Item>
                <span>推荐</span>
                <Popover
                  trigger="click"
                  placement="bottomRight"
                  content={
                    <div style={{ width: 240 }}>
                      <div style={{ marginBottom: 16 }}>
                        <div style={{ marginBottom: 6, fontWeight: 500 }}>公开度</div>
                        <Form.Item name="status" initialValue={1} noStyle>
                          <Radio.Group size="small" optionType="button" buttonStyle="solid">
                            <Radio.Button value={0}>待审</Radio.Button>
                            <Radio.Button value={1}>发布</Radio.Button>
                            <Radio.Button value={2}>加密</Radio.Button>
                            <Radio.Button value={3}>隐藏</Radio.Button>
                            <Radio.Button value={4}>私密</Radio.Button>
                          </Radio.Group>
                        </Form.Item>
                        <Form.Item noStyle shouldUpdate={(prev, cur) => prev.status !== cur.status}>
                          {({ getFieldValue }) =>
                            getFieldValue('status') === 2 ? (
                              <Form.Item name="password" style={{ marginTop: 8, marginBottom: 0 }}>
                                <Input.Password placeholder="请输入访问密码" />
                              </Form.Item>
                            ) : null
                          }
                        </Form.Item>
                      </div>
                      <div>
                        <div style={{ marginBottom: 6, fontWeight: 500 }}>权限控制</div>
                        <Form.Item name="allowComment" valuePropName="checked" initialValue={true} noStyle>
                          <Switch /> 允许评论
                        </Form.Item>
                      </div>
                    </div>
                  }
                >
                  <Button type="text" icon={<SettingOutlined />}>高级</Button>
                </Popover>
              </Space>
            </Form.Item>

            <Form.Item>
              <Space direction="vertical" style={{ width: '100%' }}>
                <Button type="primary" loading={loading} block onClick={handleSubmit}>
                  {id ? '更新文章' : '发布文章'}
                </Button>
                <Button onClick={() => navigate('/admin/article/list')} block>
                  取消
                </Button>
              </Space>
            </Form.Item>
          </Form>
        </Card>
      </div>

      {/* AI生成封面图弹窗 */}
      <Modal
        title="AI 生成封面图"
        open={aiCoverVisible}
        onCancel={handleCloseAiCover}
        maskClosable={!aiCoverLoading}
        width={720}
        footer={[
          <Button key="cancel" onClick={handleCloseAiCover} disabled={aiCoverLoading}>取消</Button>,
          <Button key="regenerate" icon={<RobotOutlined />} loading={aiCoverLoading} onClick={handleGenerateAiCover}>
            {aiCoverUrl ? '重新生成' : '生成封面图'}
          </Button>,
          <Button key="apply" type="primary" disabled={!aiCoverUrl || aiCoverLoading} onClick={handleApplyAiCover}>
            应用
          </Button>
        ]}
      >
        <div style={{ marginBottom: 16, color: '#8c8c8c', fontSize: 13 }}>
          将根据文章标题与正文内容生成封面图（模型 gpt-image-2，尺寸 1680x720），生成后自动上传到 OSS。
        </div>

        <Form layout="vertical">
          <Form.Item label="画面描述（可选）" style={{ marginBottom: 16 }}>
            <TextArea
              rows={3}
              value={aiCoverPrompt}
              onChange={(e) => setAiCoverPrompt(e.target.value)}
              placeholder="留空则根据正文自动生成画面描述，例如：科技主题，蓝紫渐变背景中漂浮的代码片段与电路纹理"
              disabled={aiCoverLoading}
            />
          </Form.Item>

          <Form.Item label="标题文本" style={{ marginBottom: 16 }}>
            <Space>
              <Switch
                checked={aiCoverWithTitle}
                onChange={setAiCoverWithTitle}
                checkedChildren="带标题"
                unCheckedChildren="不带标题"
                disabled={aiCoverLoading}
              />
              <span style={{ color: '#8c8c8c', fontSize: 13 }}>
                {aiCoverWithTitle ? '生成的图片中会渲染文章标题文字' : '生成的图片中不包含任何文字'}
              </span>
            </Space>
          </Form.Item>
        </Form>

        {aiCoverLoading ? (
          <div style={{ height: 200, display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#fafafa', borderRadius: 8 }}>
            <Space>
              <LoadingOutlined />
              <span style={{ color: '#8c8c8c' }}>AI 正在生成封面图，请稍候...</span>
            </Space>
          </div>
        ) : aiCoverUrl ? (
          <img
            src={aiCoverUrl}
            alt="AI生成封面图"
            style={{ width: '100%', borderRadius: 8, border: '1px solid #f0f0f0' }}
          />
        ) : null}
      </Modal>

      {/* AI生成候选标题弹窗 */}
      <Modal
        title="AI 生成标题"
        open={aiTitleVisible}
        onCancel={handleCloseAiTitles}
        maskClosable={!aiTitleLoading}
        width={720}
        footer={[
          <Button key="cancel" onClick={handleCloseAiTitles} disabled={aiTitleLoading}>取消</Button>,
          <Button key="regenerate" icon={<RobotOutlined />} loading={aiTitleLoading} onClick={handleGenerateTitles}>
            {aiTitleList.length ? '重新生成' : '生成标题'}
          </Button>
        ]}
      >
        <div style={{ marginBottom: 16, color: '#8c8c8c', fontSize: 13 }}>
          点击下方「生成标题」按钮，AI 将根据当前文章标题与正文生成 10 条候选标题（5 条短标题 + 5 条长标题），涵盖「标题党·藏锋」「平易近人」「真实感」三种风格，生成后点击任意一条即可应用到标题。
        </div>

        {aiTitleList.length > 0 && !aiTitleLoading ? (
          <div style={{ marginBottom: 12, padding: '6px 10px', fontSize: 12, color: '#d48806', background: '#fffbe6', borderRadius: 4 }}>
            以下为上次生成的结果；若文章内容已修改，请点击「重新生成」获取最新候选标题。
          </div>
        ) : null}

        {aiTitleLoading ? (
          <div style={{ height: 200, display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#fafafa', borderRadius: 8 }}>
            <Space>
              <LoadingOutlined />
              <span style={{ color: '#8c8c8c' }}>AI 正在生成标题，请稍候...</span>
            </Space>
          </div>
        ) : (
          aiTitleList.length ? (
            <>
              {renderTitleGroup('short')}
              {renderTitleGroup('long')}
            </>
          ) : (
            <div style={{ height: 200, display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#fafafa', borderRadius: 8 }}>
              <Space direction="vertical" align="center" size={10}>
                <RobotOutlined style={{ fontSize: 30, color: '#d9d9d9' }} />
                <span style={{ color: '#8c8c8c' }}>尚未生成候选标题，点击下方「生成标题」按钮开始生成</span>
              </Space>
            </div>
          )
        )}
      </Modal>
    </div>
  )
}

export default ArticleEdit
