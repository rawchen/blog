import React, { useState, useEffect, useRef } from 'react'
import { Table, Button, Modal, Form, Input, Select, message, Tag, Popconfirm, Space, Tooltip, Upload, Drawer, Badge, Pagination, Switch, Typography, Empty } from 'antd'
import { PlusOutlined, SearchOutlined, ReloadOutlined, ImportOutlined, SyncOutlined, DeleteOutlined, EditOutlined, LinkOutlined, FileTextOutlined, PictureOutlined } from '@ant-design/icons'
import {
  getRssFeedPage,
  saveRssFeed,
  deleteRssFeed,
  updateRssFeedStatus,
  refreshRssFeed,
  refreshAllRssFeed,
  refreshRssFeedIcon,
  importRssOpmlFile,
  importRssOpmlText,
  getRssItemPage,
  deleteRssItem,
  getRssStat,
  getRssCategoryList
} from '../../../api/rss'
import './index.css'

const { TextArea } = Input
const { Paragraph, Text } = Typography

function RssFeed() {
  const [loading, setLoading] = useState(false)
  const [dataSource, setDataSource] = useState([])
  const [pagination, setPagination] = useState({ current: 1, pageSize: 10, total: 0 })
  const [modalVisible, setModalVisible] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [form] = Form.useForm()
  const [keyword, setKeyword] = useState('')
  const [statusFilter, setStatusFilter] = useState(undefined)
  const searchTimerRef = useRef(null)

  const [stat, setStat] = useState({})
  const [categories, setCategories] = useState([])

  const [importVisible, setImportVisible] = useState(false)
  const [importLoading, setImportLoading] = useState(false)
  const [opmlText, setOpmlText] = useState('')

  const [itemDrawerOpen, setItemDrawerOpen] = useState(false)
  const [itemFeed, setItemFeed] = useState(null)
  const [itemData, setItemData] = useState([])
  const [itemLoading, setItemLoading] = useState(false)

  const [refreshingId, setRefreshingId] = useState(null)
  const [globalRefreshing, setGlobalRefreshing] = useState(false)
  const [iconRefreshingId, setIconRefreshingId] = useState(null)

  // 页面高度自适应：保证表格整体在一屏内展示，页面本身不出现滚动条
  const pageRef = useRef(null)
  const headRef = useRef(null)
  const tableWrapRef = useRef(null)
  const pagerRef = useRef(null)
  const [bodyHeight, setBodyHeight] = useState(360)

  useEffect(() => {
    const page = pageRef.current
    const parent = page && page.parentElement
    if (!parent) return undefined

    const outerHeight = el => {
      if (!el) return 0
      const cs = window.getComputedStyle(el)
      return (
        el.getBoundingClientRect().height +
        (parseFloat(cs.marginTop) || 0) +
        (parseFloat(cs.marginBottom) || 0)
      )
    }

    const compute = () => {
      const cs = window.getComputedStyle(parent)
      const avail =
        parent.clientHeight - (parseFloat(cs.paddingTop) || 0) - (parseFloat(cs.paddingBottom) || 0)
      const wrap = tableWrapRef.current
      const headerEl =
        (wrap && wrap.querySelector('.ant-table-header')) ||
        (wrap && wrap.querySelector('.ant-table-thead'))
      const next = Math.max(
        120,
        Math.floor(
          avail -
            outerHeight(headRef.current) -
            outerHeight(pagerRef.current) -
            (headerEl ? headerEl.offsetHeight : 0) -
            4
        )
      )
      setBodyHeight(prev => (prev === next ? prev : next))
    }

    compute()
    const ro = new ResizeObserver(compute)
    ro.observe(parent)
    if (headRef.current) ro.observe(headRef.current)
    window.addEventListener('resize', compute)
    return () => {
      ro.disconnect()
      window.removeEventListener('resize', compute)
    }
  }, [])

  useEffect(() => {
    fetchList()
    fetchStat()
    fetchCategories()
  }, [])

  const fetchList = async (page = 1, size = pagination.pageSize, kw = keyword, status = statusFilter) => {
    setLoading(true)
    try {
      const params = { current: page, size }
      if (kw) params.keyword = kw
      if (status !== undefined && status !== null) params.status = status
      const res = await getRssFeedPage(params)
      let records = res.data?.records || []
      let total = res.data?.total || 0
      // 当前页已越界（例如末页数据被删除）时，自动回退到最后一页
      if (!records.length && page > 1 && total > 0) {
        const lastPage = Math.max(1, Math.ceil(total / size))
        if (lastPage < page) {
          const retry = await getRssFeedPage({ ...params, current: lastPage })
          records = retry.data?.records || []
          total = retry.data?.total || total
          setDataSource(records)
          setPagination(prev => ({ ...prev, current: lastPage, pageSize: size, total }))
          return
        }
      }
      setDataSource(records)
      setPagination(prev => ({
        ...prev,
        current: page,
        pageSize: size,
        total
      }))
    } finally {
      setLoading(false)
    }
  }

  // 刷新当前页列表：保持页码、每页条数、关键字与状态筛选不变
  const reloadCurrentPage = () =>
    fetchList(pagination.current, pagination.pageSize, keyword, statusFilter)

  const fetchStat = async () => {
    try {
      const res = await getRssStat()
      setStat(res.data || {})
    } catch (e) {
      // 统计失败不阻塞列表
    }
  }

  const fetchCategories = async () => {
    try {
      const res = await getRssCategoryList()
      setCategories(res.data || [])
    } catch (e) {
      // 忽略
    }
  }

  const handleKeywordChange = e => {
    const value = e.target.value
    setKeyword(value)
    if (searchTimerRef.current) {
      clearTimeout(searchTimerRef.current)
    }
    searchTimerRef.current = setTimeout(() => {
      fetchList(1, pagination.pageSize, value, statusFilter)
    }, 300)
  }

  const handleStatusChange = value => {
    setStatusFilter(value)
    fetchList(1, pagination.pageSize, keyword, value)
  }

  const handlePaginationChange = (page, size) => {
    fetchList(page, size, keyword, statusFilter)
  }

  const handleAdd = () => {
    setEditingId(null)
    form.resetFields()
    form.setFieldsValue({ status: 1, category: '默认', fetchInterval: 30 })
    setModalVisible(true)
  }

  const handleEdit = record => {
    setEditingId(record.id)
    form.setFieldsValue({
      url: record.url,
      title: record.title,
      siteUrl: record.siteUrl,
      icon: record.icon,
      description: record.description,
      category: record.category,
      status: record.status,
      fetchInterval: record.fetchInterval
    })
    setModalVisible(true)
  }

  const handleSubmit = async () => {
    const values = await form.validateFields()
    const payload = { ...values, id: editingId }
    // 分组可能为数组（tags 模式），取第一个
    if (Array.isArray(payload.category)) {
      payload.category = payload.category.length ? payload.category[0] : '默认'
    }
    // 开关值统一转换为 1/0
    if (payload.status !== undefined && payload.status !== null) {
      payload.status = payload.status === true || payload.status === 1 ? 1 : 0
    }
    await saveRssFeed(payload)
    message.success(editingId ? '更新成功' : '新增成功，已自动解析站点图标并转存OSS')
    setModalVisible(false)
    form.resetFields()
    reloadCurrentPage()
    fetchStat()
    // 延迟刷新统计，等待异步抓取完成
    setTimeout(() => {
      fetchStat()
      reloadCurrentPage()
    }, 5000)
  }

  const handleDelete = async id => {
    await deleteRssFeed(id)
    message.success('删除成功')
    reloadCurrentPage()
    fetchStat()
  }

  const handleToggleStatus = async (record, checked) => {
    await updateRssFeedStatus(record.id, checked ? 1 : 0)
    message.success(checked ? '已启用' : '已停用')
    reloadCurrentPage()
  }

  const handleRefreshOne = async record => {
    setRefreshingId(record.id)
    try {
      const res = await refreshRssFeed(record.id)
      if (res.data?.message) {
        message.success(res.data.message)
      }
      reloadCurrentPage()
      fetchStat()
    } finally {
      setRefreshingId(null)
    }
  }

  const handleRefreshIcon = async record => {
    setIconRefreshingId(record.id)
    try {
      const res = await refreshRssFeedIcon(record.id)
      message.success('图标已重新解析并存储到OSS')
      reloadCurrentPage()
    } finally {
      setIconRefreshingId(null)
    }
  }

  const handleRefreshAll = async () => {
    setGlobalRefreshing(true)
    try {
      await refreshAllRssFeed()
      message.success('刷新任务已提交，稍后自动同步到朋友圈')
      setTimeout(() => {
        reloadCurrentPage()
        fetchStat()
      }, 8000)
    } finally {
      setGlobalRefreshing(false)
    }
  }

  const handleImportFile = async file => {
    setImportLoading(true)
    try {
      const res = await importRssOpmlFile(file)
      message.success(res.data?.message || '导入完成')
      setImportVisible(false)
      fetchList()
      fetchStat()
      fetchCategories()
    } finally {
      setImportLoading(false)
    }
    return false
  }

  const handleImportText = async () => {
    if (!opmlText.trim()) {
      message.warning('请粘贴OPML内容')
      return
    }
    setImportLoading(true)
    try {
      const res = await importRssOpmlText(opmlText)
      message.success(res.data?.message || '导入完成')
      setImportVisible(false)
      setOpmlText('')
      fetchList()
      fetchStat()
      fetchCategories()
    } finally {
      setImportLoading(false)
    }
  }

  const handleOpenItems = async record => {
    setItemFeed(record)
    setItemDrawerOpen(true)
    await fetchItems(record.id)
  }

  const fetchItems = async feedId => {
    setItemLoading(true)
    try {
      const res = await getRssItemPage({ current: 1, size: 20, feedId })
      setItemData(res.data?.records || [])
    } finally {
      setItemLoading(false)
    }
  }

  const handleDeleteItem = async id => {
    await deleteRssItem(id)
    message.success('删除成功')
    fetchItems(itemFeed.id)
    fetchStat()
  }

  const columns = [
    {
      title: '订阅源',
      dataIndex: 'title',
      key: 'title',
      width: 200,
      render: (text, record) => (
        <div className="rss-title-cell">
          {record.icon ? (
            <img
              src={record.icon}
              alt=""
              className="rss-feed-icon"
              onError={e => { e.target.style.visibility = 'hidden' }}
            />
          ) : (
            <span className="rss-feed-icon rss-feed-icon-empty">
              <PictureOutlined />
            </span>
          )}
          <Tooltip title={text || record.url}>
            <span className="rss-ellipsis rss-feed-title">{text || record.url}</span>
          </Tooltip>
        </div>
      )
    },
    {
      title: '订阅地址',
      dataIndex: 'url',
      key: 'url',
      width: 320,
      render: text => (
        <Tooltip title={text}>
          <a
            className="rss-ellipsis rss-feed-url"
            href={text}
            target="_blank"
            rel="noreferrer"
            onClick={e => e.stopPropagation()}
          >
            {text}
          </a>
        </Tooltip>
      )
    },
    {
      title: '站点首页',
      dataIndex: 'siteUrl',
      key: 'siteUrl',
      width: 220,
      render: text =>
        text ? (
          <Tooltip title={text}>
            <a
              className="rss-ellipsis rss-feed-url"
              href={text}
              target="_blank"
              rel="noreferrer"
              onClick={e => e.stopPropagation()}
            >
              {text}
            </a>
          </Tooltip>
        ) : (
          '-'
        )
    },
    {
      title: '分组',
      dataIndex: 'category',
      key: 'category',
      width: 100,
      render: text => (text ? <Tag color="blue">{text}</Tag> : '-')
    },
    {
      title: '条目',
      dataIndex: 'itemCount',
      key: 'itemCount',
      width: 80,
      align: 'center'
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (text, record) => (
        <Space size={8}>
          <Switch checked={text === 1} onChange={checked => handleToggleStatus(record, checked)} />
          {record.errorCount > 0 && (
            <Tooltip title={`连续失败 ${record.errorCount} 次：${record.lastFetchMessage || ''}`}>
              <Badge status="error" text={<Text type="danger">失败</Text>} />
            </Tooltip>
          )}
        </Space>
      )
    },
    {
      title: '最后抓取',
      dataIndex: 'lastFetchTime',
      key: 'lastFetchTime',
      width: 200,
      render: (text, record) => (
        <div className="rss-fetch-cell">
          <span className="rss-fetch-time">
            {text ? new Date(text).toLocaleString() : '未抓取'}
          </span>
          {record.lastFetchMessage && (
            <Tooltip title={record.lastFetchMessage}>
              <span className="rss-fetch-msg">{record.lastFetchMessage}</span>
            </Tooltip>
          )}
        </div>
      )
    },
    {
      title: '操作',
      key: 'action',
      width: 200,
      render: (_, record) => (
        <Space size={8}>
          <Tooltip title="查看条目">
            <Button icon={<FileTextOutlined />} onClick={() => handleOpenItems(record)} />
          </Tooltip>
          <Tooltip title="立即抓取">
            <Button
              icon={<SyncOutlined spin={refreshingId === record.id} />}
              loading={refreshingId === record.id}
              onClick={() => handleRefreshOne(record)}
            />
          </Tooltip>
          <Tooltip title="重新解析站点图标">
            <Button
              icon={<PictureOutlined spin={iconRefreshingId === record.id} />}
              loading={iconRefreshingId === record.id}
              onClick={() => handleRefreshIcon(record)}
            />
          </Tooltip>
          <Tooltip title="编辑">
            <Button icon={<EditOutlined />} onClick={() => handleEdit(record)} />
          </Tooltip>
          <Popconfirm title="删除订阅源及其全部条目？" onConfirm={() => handleDelete(record.id)} okText="确认" cancelText="取消">
            <Button danger icon={<DeleteOutlined />} />
          </Popconfirm>
        </Space>
      )
    }
  ]

  const itemColumns = [
    {
      title: '标题',
      dataIndex: 'title',
      key: 'title',
      render: (text, record) => (
        <Space direction="vertical" size={0}>
          <a href={record.link} target="_blank" rel="noreferrer">{text}</a>
          {record.summary && (
            <Text type="secondary" style={{ fontSize: 12 }} ellipsis>
              {record.summary}
            </Text>
          )}
        </Space>
      )
    },
    {
      title: '发布时间',
      dataIndex: 'publishedTime',
      key: 'publishedTime',
      width: 160,
      render: text => (text ? new Date(text).toLocaleString() : '-')
    },
    {
      title: '操作',
      key: 'action',
      width: 70,
      render: (_, record) => (
        <Popconfirm title="删除该条目？" onConfirm={() => handleDeleteItem(record.id)} okText="确认" cancelText="取消">
          <Button size="small" danger icon={<DeleteOutlined />} />
        </Popconfirm>
      )
    }
  ]

  return (
    <div className="rss-page" ref={pageRef}>
      <div className="rss-page-head" ref={headRef}>
        <div className="rss-stat-bar">
          <span className="rss-stat">
            <span className="rss-stat-label">订阅源</span>
            <b>{stat.feedCount || 0}</b>
          </span>
          <span className="rss-stat">
            <span className="rss-stat-label">启用中</span>
            <b style={{ color: '#3f8600' }}>{stat.enabledFeedCount || 0}</b>
          </span>
          <span className="rss-stat">
            <span className="rss-stat-label">条目总数</span>
            <b>{stat.itemCount || 0}</b>
          </span>
          <span className="rss-stat">
            <span className="rss-stat-label">今日新增</span>
            <b style={{ color: '#cf1322' }}>{stat.todayItemCount || 0}</b>
          </span>
        </div>

        <div className="rss-toolbar">
          <Input
            prefix={<SearchOutlined />}
            placeholder="搜索标题或地址"
            allowClear
            onChange={handleKeywordChange}
            style={{ width: 240 }}
          />
          <Select
            allowClear
            placeholder="全部状态"
            style={{ width: 130 }}
            value={statusFilter}
            onChange={handleStatusChange}
            options={[
              { value: 1, label: '启用中' },
              { value: 0, label: '已停用' }
            ]}
          />
          <Button type="primary" icon={<PlusOutlined />} onClick={handleAdd}>
            新增订阅源
          </Button>
          <Button icon={<ImportOutlined />} onClick={() => setImportVisible(true)}>
            导入 OPML
          </Button>
          <Button icon={<ReloadOutlined />} loading={globalRefreshing} onClick={handleRefreshAll}>
            全部刷新
          </Button>
        </div>
      </div>

      <div className="rss-table-wrap" ref={tableWrapRef}>
        <Table
          className="rss-table"
          rowKey="id"
          columns={columns}
          dataSource={dataSource}
          loading={loading}
          pagination={false}
          scroll={{ x: 1380, y: bodyHeight }}
        />

        <div className="rss-pagination" ref={pagerRef}>
          <Pagination
            current={pagination.current}
            pageSize={pagination.pageSize}
            total={pagination.total}
            showSizeChanger
            pageSizeOptions={['10', '20', '50', '100']}
            showTotal={total => `共 ${total} 个订阅源`}
            onChange={handlePaginationChange}
          />
        </div>
      </div>

      <Modal
        title={editingId ? '编辑订阅源' : '新增订阅源'}
        open={modalVisible}
        onCancel={() => {
          setModalVisible(false)
          form.resetFields()
        }}
        onOk={handleSubmit}
        okText="保存"
        cancelText="取消"
        destroyOnClose
      >
        <Form form={form} layout="vertical" style={{ marginTop: 16 }}>
          <Form.Item
            name="url"
            label="订阅地址"
            rules={[{ required: true, message: '请输入订阅地址' }]}
          >
            <Input placeholder="https://example.com/feed.xml" />
          </Form.Item>
          <Form.Item name="title" label="标题（留空则自动探测）">
            <Input placeholder="站点名称" />
          </Form.Item>
          <Form.Item name="category" label="分组">
            <Select
              showSearch
              placeholder="选择或输入分组"
              options={categories.map(c => ({ value: c, label: c }))}
              mode="tags"
              maxTagCount={3}
            />
          </Form.Item>
          <Form.Item name="siteUrl" label="站点首页">
            <Input placeholder="https://example.com" />
          </Form.Item>
          <Form.Item name="icon" label="图标地址">
            <Input placeholder="留空则自动抓取站点首页图标（解析 link rel=icon）并存至 OSS" />
          </Form.Item>
          <Form.Item name="fetchInterval" label="刷新间隔（分钟）">
            <Input type="number" min={1} />
          </Form.Item>
          <Form.Item name="status" label="状态" valuePropName="checked">
            <Switch checkedChildren="启用" unCheckedChildren="停用" />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title="导入 OPML 订阅列表"
        open={importVisible}
        onCancel={() => setImportVisible(false)}
        footer={[
          <Button key="cancel" onClick={() => setImportVisible(false)}>
            取消
          </Button>,
          <Button key="text" type="primary" loading={importLoading} onClick={handleImportText}>
            导入粘贴内容
          </Button>
        ]}
      >
        <Paragraph type="secondary" style={{ marginTop: 8 }}>
          从 FreshRSS / Tiny Tiny RSS 等阅读器导出 OPML 后上传，即可快速迁移订阅列表。
        </Paragraph>
        <Upload.Dragger accept=".opml,.xml,text/xml" showUploadList={false} beforeUpload={handleImportFile} disabled={importLoading}>
          <p className="ant-upload-drag-icon">
            <LinkOutlined />
          </p>
          <p className="ant-upload-text">点击或拖拽 OPML 文件到此处上传</p>
        </Upload.Dragger>
        <div style={{ marginTop: 16 }}>
          <Text type="secondary">也可以直接粘贴 OPML 文本内容：</Text>
          <TextArea
            rows={6}
            value={opmlText}
            onChange={e => setOpmlText(e.target.value)}
            placeholder="<opml version=&quot;1.0&quot;>...</opml>"
            style={{ marginTop: 8 }}
          />
        </div>
      </Modal>

      <Drawer
        title={`条目列表 - ${itemFeed?.title || ''}`}
        width={720}
        open={itemDrawerOpen}
        onClose={() => setItemDrawerOpen(false)}
        extra={
          <Button icon={<SyncOutlined />} onClick={() => itemFeed && fetchItems(itemFeed.id)}>
            刷新
          </Button>
        }
      >
        <Table
          rowKey="id"
          columns={itemColumns}
          dataSource={itemData}
          loading={itemLoading}
          pagination={false}
          locale={{ emptyText: <Empty description="暂无条目" /> }}
        />
      </Drawer>
    </div>
  )
}

export default RssFeed
