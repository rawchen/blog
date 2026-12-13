import React, { useState, useEffect } from 'react'
import { Form, Input, InputNumber, Button, message, Spin, Card, Switch, Row, Col, Tooltip, DatePicker } from 'antd'
import { QuestionCircleOutlined } from '@ant-design/icons'
import dayjs from 'dayjs'
import { getAllConfig, updateConfigs } from '../../../api/config'

// 字段映射：驼峰 -> 下划线
const camelToSnake = {
  siteName: 'site_name',
  siteUrl: 'site_url',
  siteDescription: 'site_description',
  siteKeywords: 'site_keywords',
  siteLogo: 'site_logo',
  siteLogoDark: 'site_logo_dark',
  siteFooterLogo: 'site_footer_logo',
  siteFooterLogoDark: 'site_footer_logo_dark',
  siteFavicon: 'site_favicon',
  footerInfo: 'footer_info',
  skillList: 'skill_list',
  typewriterEnabled: 'typewriter_enabled',
  siteIcp: 'site_icp',
  githubUrl: 'github_url',
  telegramUrl: 'telegram_url',
  weiboUrl: 'weibo_url',
  zhihuUrl: 'zhihu_url',
  twitterUrl: 'twitter_url',
  email: 'email',
  wechatQrcode: 'wechat_qrcode',
  qqNumber: 'qq_number',
  statsUrl: 'stats_url',
  trackingCode: 'tracking_code',
  ossEnabled: 'oss_enabled',
  ossStyleArticle: 'oss_style_article',
  ossStyleCover: 'oss_style_cover',
  ossStyleLogo: 'oss_style_logo',
  gravatarDomain: 'gravatar_domain',
  musicU: 'music_u',
  musicQqCookie: 'music_qq_cookie',
  musicKugouCookie: 'music_kugou_cookie',
  articlePageSize: 'article_page_size',
  relatedPostsEnabled: 'related_posts_enabled',
  commentEnabled: 'comment_enabled',
  mailEnabled: 'mail_enabled',
  totalPv: 'total_pv',
  totalUv: 'total_uv',
  siteCreateDate: 'site_create_date',
  htmlRenderEnabled: 'html_render_enabled',
  rewardEnabled: 'reward_enabled',
  navLinks: 'nav_links'
}

// 字段映射：下划线 -> 驼峰
const snakeToCamel = Object.fromEntries(
  Object.entries(camelToSnake).map(([k, v]) => [v, k])
)

function Setting() {
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  const [ossEnabled, setOssEnabled] = useState(true)
  const [commentEnabled, setCommentEnabled] = useState(false)
  const [mailEnabled, setMailEnabled] = useState(false)
  const [typewriterEnabled, setTypewriterEnabled] = useState(true)
  const [htmlRenderEnabled, setHtmlRenderEnabled] = useState(false)
  const [rewardEnabled, setRewardEnabled] = useState(false)
  const [relatedPostsEnabled, setRelatedPostsEnabled] = useState(true)
  const [form] = Form.useForm()

  useEffect(() => {
    loadConfig()
  }, [])

  const loadConfig = async () => {
    setLoading(true)
    try {
      const res = await getAllConfig()
      if (res.data && Array.isArray(res.data)) {
        // 将配置列表转换为对象 { configKey: configValue }
        const configMap = {}
        res.data.forEach(item => {
          configMap[item.configKey] = item.configValue
        })

        // 驼峰转下划线填充表单
        const formValues = {}
        Object.entries(camelToSnake).forEach(([camelKey, snakeKey]) => {
          let value = configMap[snakeKey]
          // 布尔值字段特殊处理
          if (camelKey === 'ossEnabled' || camelKey === 'commentEnabled' || camelKey === 'mailEnabled' || camelKey === 'typewriterEnabled' || camelKey === 'htmlRenderEnabled' || camelKey === 'rewardEnabled' || camelKey === 'relatedPostsEnabled') {
            value = value === true || value === 'true'
          }
          // 日期字段转为dayjs对象
          if (camelKey === 'siteCreateDate' && value) {
            value = dayjs(value)
          }
          // 导航链接字段特殊处理
          if (camelKey === 'navLinks' && value) {
            try {
              const navLinksArray = JSON.parse(value)
              // 将数组拆分为单独的表单字段
              navLinksArray.forEach((link, index) => {
                formValues[`nav_link_${index + 1}_name`] = link.name || ''
                formValues[`nav_link_${index + 1}_url`] = link.url || ''
              })
            } catch (e) {
              console.error('解析导航链接失败', e)
            }
          } else {
            formValues[snakeKey] = value ?? ''
          }
        })
        // 暗色主题 Logo 未配置时给出默认值，便于直接修改
        if (!formValues['site_logo_dark']) {
          formValues['site_logo_dark'] = '/logo-dark.png'
        }
        if (!formValues['site_footer_logo_dark']) {
          formValues['site_footer_logo_dark'] = '/logo-footer-dark.png'
        }
        form.setFieldsValue(formValues)
        setOssEnabled(formValues['oss_enabled'])
        setCommentEnabled(formValues['comment_enabled'])
        setMailEnabled(formValues['mail_enabled'])
        setTypewriterEnabled(formValues['typewriter_enabled'])
        setHtmlRenderEnabled(formValues['html_render_enabled'])
        setRewardEnabled(formValues['reward_enabled'])
        setRelatedPostsEnabled(formValues['related_posts_enabled'] ?? true)
      }
    } catch (e) {
      console.error('加载配置失败', e)
    } finally {
      setLoading(false)
    }
  }

  const handleSave = async () => {
    setSaving(true)
    try {
      const values = await form.validateFields()
      // 处理布尔值字段转字符串
      if (values.oss_enabled !== undefined) {
        values.oss_enabled = String(values.oss_enabled)
      }
      if (values.comment_enabled !== undefined) {
        values.comment_enabled = String(values.comment_enabled)
      }
      if (values.mail_enabled !== undefined) {
        values.mail_enabled = String(values.mail_enabled)
      }
      if (values.typewriter_enabled !== undefined) {
        values.typewriter_enabled = String(values.typewriter_enabled)
      }
      if (values.html_render_enabled !== undefined) {
        values.html_render_enabled = String(values.html_render_enabled)
      }
      if (values.reward_enabled !== undefined) {
        values.reward_enabled = String(values.reward_enabled)
      }
      if (values.related_posts_enabled !== undefined) {
        values.related_posts_enabled = String(values.related_posts_enabled)
      }
      // 处理数字字段转字符串
      if (values.total_pv !== undefined && values.total_pv !== null) {
        values.total_pv = String(values.total_pv)
      }
      if (values.total_uv !== undefined && values.total_uv !== null) {
        values.total_uv = String(values.total_uv)
      }
      // 处理日期字段转字符串
      if (values.site_create_date && dayjs.isDayjs(values.site_create_date)) {
        values.site_create_date = values.site_create_date.format('YYYY-MM-DD')
      }
      // 处理导航链接字段转JSON字符串
      const navLinksArray = []
      for (let i = 1; i <= 4; i++) {
        const name = values[`nav_link_${i}_name`]
        const url = values[`nav_link_${i}_url`]
        if (name && url) {
          navLinksArray.push({ name, url })
        }
      }
      if (navLinksArray.length > 0) {
        values.nav_links = JSON.stringify(navLinksArray)
      } else {
        values.nav_links = ''
      }
      // 删除单独的导航链接字段
      for (let i = 1; i <= 4; i++) {
        delete values[`nav_link_${i}_name`]
        delete values[`nav_link_${i}_url`]
      }
      // 直接发送下划线格式
      const configs = Object.entries(values)
        .filter(([key, v]) => key !== 'music_qq_cookie' && key !== 'music_kugou_cookie' && v !== undefined && v !== '')
        .map(([key, value]) => ({ configKey: key, configValue: value }))
      // Cookie 允许被清空，不能被上面的空值过滤逻辑丢弃
      if (values.music_qq_cookie !== undefined) {
        configs.push({ configKey: 'music_qq_cookie', configValue: values.music_qq_cookie })
      }
      if (values.music_kugou_cookie !== undefined) {
        configs.push({ configKey: 'music_kugou_cookie', configValue: values.music_kugou_cookie })
      }
      await updateConfigs(configs)
      message.success('保存成功')
      // 更新 localStorage 缓存，转换为驼峰格式
      const cacheData = {}
      Object.entries(values).forEach(([key, value]) => {
        const camelKey = snakeToCamel[key]
        if (camelKey) {
          // 布尔值字段保持布尔值
          if (camelKey === 'ossEnabled' || camelKey === 'commentEnabled' || camelKey === 'mailEnabled' || camelKey === 'typewriterEnabled' || camelKey === 'htmlRenderEnabled' || camelKey === 'rewardEnabled' || camelKey === 'relatedPostsEnabled') {
            cacheData[camelKey] = value === 'true'
          } else {
            cacheData[camelKey] = value
          }
        }
      })
      localStorage.setItem('site_config', JSON.stringify(cacheData))
    } catch (e) {
      console.error('保存失败', e)
    } finally {
      setSaving(false)
    }
  }

  return (
    <Form
      form={form}
      labelCol={{ span: 4 }}
      wrapperCol={{ span: 20 }}
      onFinish={handleSave}
    >
      <Spin spinning={loading}>
        <Row gutter={24}>
          <Col span={12}>
            <Card title="网站基础设置">
              <Form.Item label="站点名称" name="site_name">
                <Input placeholder="请输入站点名称" />
              </Form.Item>
              <Form.Item label={<span><Tooltip title="网站完整URL，用于feed、表情邮件永久图片链接等场景。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 网站地址</span>} name="site_url">
                <Input placeholder="如：https://example.com" />
              </Form.Item>
              <Form.Item label="站点描述" name="site_description">
                <Input placeholder="请输入站点描述" />
              </Form.Item>
              <Form.Item label="站点关键词" name="site_keywords">
                <Input placeholder="多个关键词用逗号分隔" />
              </Form.Item>
              <Form.Item
                label={<span><Tooltip title="浅色主题使用的站点 Logo；暗色主题请填写右侧的暗色 Logo。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 站点Logo</span>}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Form.Item name="site_logo" noStyle>
                    <Input placeholder="浅色主题 Logo，如 /logo.png" style={{ flex: 1, minWidth: 0 }} />
                  </Form.Item>
                  <Form.Item name="site_logo_dark" noStyle>
                    <Input placeholder="暗色主题 Logo，如 /logo-dark.png" style={{ flex: 1, minWidth: 0 }} />
                  </Form.Item>
                </div>
              </Form.Item>
              <Form.Item
                label={<span><Tooltip title="浅色主题使用的页脚 Logo；暗色主题请填写右侧的暗色 Logo。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 页脚Logo</span>}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Form.Item name="site_footer_logo" noStyle>
                    <Input placeholder="浅色主题 页脚Logo，如 /logo-footer.png" style={{ flex: 1, minWidth: 0 }} />
                  </Form.Item>
                  <Form.Item name="site_footer_logo_dark" noStyle>
                    <Input placeholder="暗色主题 页脚Logo，如 /logo-footer-dark.png" style={{ flex: 1, minWidth: 0 }} />
                  </Form.Item>
                </div>
              </Form.Item>
              <Form.Item label="站点Favicon" name="site_favicon">
                <Input placeholder="Favicon图标URL" />
              </Form.Item>
              <Form.Item label="备案号" name="site_icp">
                <Input placeholder="如：粤ICP备12345678号" />
              </Form.Item>
              <Form.Item label="GitHub链接" name="github_url">
                <Input placeholder="GitHub主页URL" />
              </Form.Item>
              <Form.Item label="电报链接" name="telegram_url">
                <Input placeholder="Telegram链接URL" />
              </Form.Item>
              <Form.Item label="微博链接" name="weibo_url">
                <Input placeholder="微博主页URL" />
              </Form.Item>
              <Form.Item label="知乎链接" name="zhihu_url">
                <Input placeholder="知乎主页URL" />
              </Form.Item>
              <Form.Item label="推特链接" name="twitter_url">
                <Input placeholder="Twitter主页URL" />
              </Form.Item>
              <Form.Item label="邮箱" name="email">
                <Input placeholder="联系邮箱" />
              </Form.Item>
              <Form.Item label="QQ号" name="qq_number">
                <Input placeholder="QQ号码" />
              </Form.Item>
            </Card>
          </Col>
          <Col span={12}>
            <Card title="系统设置">
              <Form.Item label="统计链接" name="stats_url">
                <Input placeholder="统计查看链接，如 https://umami.example.com"/>
              </Form.Item>
              <Form.Item label="跟踪代码" name="tracking_code">
                <Input.TextArea rows={2}
                                placeholder='跟踪脚本代码，如：<script async defer src="https://umami.example.com/umami.js"></script>'/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="开启OSS云存储上传图片：文章图片处理样式/封面图片处理样式/Logo图片处理样式"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> OSS上传</span>}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Form.Item name="oss_enabled" valuePropName="checked" noStyle>
                    <Switch checkedChildren="开" unCheckedChildren="关" onChange={(checked) => setOssEnabled(checked)}/>
                  </Form.Item>
                  {ossEnabled && (
                    <>
                      <Form.Item name="oss_style_article" noStyle>
                        <Input placeholder="?x-oss-process=style/article"/>
                      </Form.Item>
                      <Form.Item name="oss_style_cover" noStyle>
                        <Input placeholder="?x-oss-process=style/cover"/>
                      </Form.Item>
                      <Form.Item name="oss_style_logo" noStyle>
                        <Input placeholder="?x-oss-process=style/logo"/>
                      </Form.Item>
                    </>
                  )}
                </div>
              </Form.Item>
              <Form.Item label="Gravatar域名" name="gravatar_domain">
                <Input placeholder="如：weavatar.com，为空则默认使用weavatar.com"/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="用户身份验证令牌，关联网易云音乐账号信息，用于解除VIP歌曲30秒限制。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 网易云令牌</span>} name="music_u">
                <Input placeholder="登录music.163.com后Cookie中MUSIC_U"/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="QQ音乐账号Cookie。登录y.qq.com后复制完整Cookie（需包含uin、qqmusic_key等登录态），服务端将按该账号的会员权限校验VIP曲目地址；账号无绿钻权限时VIP曲目仍无法播放，但可自动改用其它平台的同名音源。留空则使用匿名访问。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> QQ音乐Cookie</span>} name="music_qq_cookie">
                <Input placeholder="登录y.qq.com后复制完整Cookie，例如 uin=xxx; qqmusic_key=xxx; psrf_qqaccess_token=xxx; ..."/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="酷狗音乐账号Cookie。登录kugou.com后复制Cookie（需包含 t 与 KugooID），服务端将使用签名接口获取播放地址，成功率与音质优于匿名访问。留空则使用匿名访问。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 酷狗音乐Cookie</span>} name="music_kugou_cookie">
                <Input placeholder="登录kugou.com后复制Cookie，例如 t=xxx; KugooID=xxx; kg_mid=xxx; uuid=xxx; ..."/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="打字机效果循环显示的技能，逗号分隔"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 打字机</span>}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Form.Item name="typewriter_enabled" valuePropName="checked" noStyle>
                    <Switch checkedChildren="开" unCheckedChildren="关" onChange={(checked) => setTypewriterEnabled(checked)}/>
                  </Form.Item>
                  {typewriterEnabled && (
                    <Form.Item name="skill_list" noStyle style={{ flex: 1 }}>
                      <Input placeholder="写博客,极简化,户外运动"/>
                    </Form.Item>
                  )}
                </div>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="系统自动累积，清理日志前会自动保存。可手动设置初始值。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 历史累积PV</span>} name="total_pv">
                <InputNumber min={0} style={{width: '100%'}} placeholder="历史累积总访问量"/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="系统自动累积，清理日志前会自动保存。可手动设置初始值。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 历史累积UV</span>} name="total_uv">
                <InputNumber min={0} style={{width: '100%'}} placeholder="历史累积独立访客数"/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="用于在页脚计算网站已运行时间。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 建站日期</span>} name="site_create_date">
                <DatePicker style={{width: '100%'}} placeholder="选择建站日期"/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="首页文章列表每页显示的文章数量。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 文章分页大小</span>} name="article_page_size">
                <InputNumber min={1} max={50} style={{width: '100%'}} placeholder="默认10"/>
              </Form.Item>
              <Form.Item label={<span><Tooltip title="首页顶部导航链接，最多4个。留空则不显示。"><QuestionCircleOutlined style={{ color: '#999', marginLeft: 4 }} /></Tooltip> 导航链接</span>}>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  {[1, 2, 3, 4].map(i => (
                    <div key={i} style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <Form.Item name={`nav_link_${i}_name`} noStyle style={{ flex: 1 }}>
                        <Input placeholder={`链接${i}名称`} />
                      </Form.Item>
                      <Form.Item name={`nav_link_${i}_url`} noStyle style={{ flex: 2 }}>
                        <Input placeholder={`链接${i}URL`} />
                      </Form.Item>
                    </div>
                  ))}
                </div>
              </Form.Item>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px 24px', marginBottom: 24 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <Tooltip title="开启后文章底部显示相关文章推荐。"><QuestionCircleOutlined style={{ color: '#999' }} /></Tooltip>
                    <span>相关文章</span>
                    <Form.Item name="related_posts_enabled" valuePropName="checked" noStyle>
                      <Switch checkedChildren="开" unCheckedChildren="关" onChange={(checked) => setRelatedPostsEnabled(checked)}/>
                    </Form.Item>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <span>评论审核</span>
                    <Form.Item name="comment_enabled" valuePropName="checked" noStyle>
                      <Switch checkedChildren="开" unCheckedChildren="关" onChange={(checked) => setCommentEnabled(checked)}/>
                    </Form.Item>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <span>邮件通知</span>
                    <Form.Item name="mail_enabled" valuePropName="checked" noStyle>
                      <Switch checkedChildren="开" unCheckedChildren="关" onChange={(checked) => setMailEnabled(checked)}/>
                    </Form.Item>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <Tooltip title="开启后文章底部显示打赏按钮，点击弹出二维码。"><QuestionCircleOutlined style={{ color: '#999' }} /></Tooltip>
                    <span>打赏</span>
                    <Form.Item name="reward_enabled" valuePropName="checked" noStyle>
                      <Switch checkedChildren="开" unCheckedChildren="关" onChange={(checked) => setRewardEnabled(checked)}/>
                    </Form.Item>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <Tooltip title="开启后文章中的HTML标签将被渲染为真实元素，关闭则HTML标签以纯文本显示。"><QuestionCircleOutlined style={{ color: '#999' }} /></Tooltip>
                    <span>渲染HTML</span>
                    <Form.Item name="html_render_enabled" valuePropName="checked" noStyle>
                      <Switch checkedChildren="开" unCheckedChildren="关" onChange={(checked) => setHtmlRenderEnabled(checked)}/>
                    </Form.Item>
                  </div>
                </div>
            </Card>
          </Col>
        </Row>
        <div style={{marginTop: 24, textAlign: 'center'}}>
          <Button type="primary" htmlType="submit" loading={saving}>
            保存设置
          </Button>
        </div>
      </Spin>
    </Form>
  )
}

export default Setting