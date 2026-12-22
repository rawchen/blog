import React, { useState, useEffect, useRef } from 'react'
import { Table, Button, Modal, Form, Input, Select, message, Tag, Popconfirm, Space, Tooltip, Upload, Drawer, Badge, Statistic, Row, Col, Switch, Typography, Empty } from 'antd'
import { PlusOutlined, SearchOutlined, ReloadOutlined, ImportOutlined, SyncOutlined, DeleteOutlined, EditOutlined, LinkOutlined, FileTextOutlined } from '@ant-design/icons'
import {
  getRssFeedPage,
  saveRssFeed,
  deleteRssFeed,
  updateRssFeedStatus,
  refreshRssFeed,
  refreshAllRssFeed,
  importRssOpmlFile,
  importRssOpmlText,
  getRssItemPage,
  deleteRssItem,
  getRssStat,
  getRssCategoryList
} from '../../../api/rss'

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
      setDataSource(res.data?.records || [])
      setPagination(prev => ({
        ...prev,
        current: page,
        pageSize: size,
        total: res.data?.total || 0
      }))
    } finally {
      setLoading(false)
    }
  }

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

  const handleTableChange = page => {
    fetchList(page.current, page.pageSize, keyword, statusFilter)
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
    message.success(editingId ? '更新成功' : '新增成功，正在自动抓取一次')
    setModalVisible(false)
    form.resetFields()
    fetchList()
    fetchStat()
    // 延迟刷新统计，等待异步抓取完成
    setTimeout(() => {
      fetchStat()
      fetchList(pagination.current, pagination.pageSize, keyword, statusFilter)
    }, 5000)
  }

  const handleDelete = async id => {
    await deleteRssFeed(id)
    message.success('删除成功')
    fetchList()
    fetchStat()
  }

  const handleToggleStatus = async (record, checked) => {
    await updateRssFeedStatus(record.id, checked ? 1 : 0)
    message.success(checked ? '已启用' : '已停用')
    fetchList()
  }

  const handleRefreshOne = async record => {
    setRefreshingId(record.id)
    try {
      const res = await refreshRssFeed(record.id)
      if (res.data?.message) {
        message.success(res.data.message)
      }
      fetchList()
      fetchStat()
    } finally {
      setRefreshingId(null)
    }
  }

  const handleRefreshAll = async () => {
    setGlobalRefreshing(true)
    try {
      await refreshAllRssFeed()
      message.success('刷新任务已提交，稍后自动同步到朋友圈')
      setTimeout(() => {
        fetchList()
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
      render: (text, record) => (
        <Space direction="vertical" size={0}>
          <Space size={6}>
            {record.icon && <img src={record.icon} alt="" style={{ width: 16, height: 16, borderRadius: 3 }} onError={e => { e.target.style.visibility = 'hidden' }} />}
            <Text strong>{text || record.url}</Text>
          </Space>
          <Tooltip title={record.url}>
            <Text type="secondary" style={{ fontSize: 12 }} ellipsis>
              {record.url}
            </Text>
          </Tooltip>
        </Space>
      )
    },
    {
      title: '分组',
      dataIndex: 'category',
      key: 'category',
      width: 110,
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
      width: 90,
      render: (text, record) => (
        <Space direction="vertical" size={2}>
          <Switch size="small" checked={text === 1} onChange={checked => handleToggleStatus(record, checked)} />
          {record.errorCount > 0 && (
            <Tooltip title={`连续失败 ${record.errorCount} 次：${record.lastFetchMessage || ''}`}>
              <Badge status="error" text={<Text type="danger" style={{ fontSize: 12 }}>失败</Text>} />
            </Tooltip>
          )}
        </Space>
      )
    },
    {
      title: '最后抓取',
      dataIndex: 'lastFetchTime',
      key: 'lastFetchTime',
      width: 170,
      render: (text, record) => (
        <Space direction="vertical" size={0}>
          <Text style={{ fontSize: 12 }}>{text ? new Date(text).toLocaleString() : '未抓取'}</Text>
          {record.lastFetchMessage && (
            <Tooltip title={record.lastFetchMessage}>
              <Text type="secondary" style={{ fontSize: 12 }} ellipsis>
                {record.lastFetchMessage}
              </Text>
            </Tooltip>
          )}
        </Space>
      )
    },
    {
      title: '操作',
      key: 'action',
      width: 210,
      render: (_, record) => (
        <Space size={4}>
          <Tooltip title="查看条目">
            <Button size="small" icon={<FileTextOutlined />} onClick={() => handleOpenItems(record)} />
          </Tooltip>
          <Tooltip title="立即抓取">
            <Button
              size="small"
              icon={<SyncOutlined spin={refreshingId === record.id} />}
              loading={refreshingId === record.id}
              onClick={() => handleRefreshOne(record)}
            />
          </Tooltip>
          <Tooltip title="编辑">
            <Button size="small" icon={<EditOutlined />} onClick={() => handleEdit(record)} />
          </Tooltip>
          <Popconfirm title="删除订阅源及其全部条目？" onConfirm={() => handleDelete(record.id)} okText="确认" cancelText="取消">
            <Button size="small" danger icon={<DeleteOutlined />} />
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
    <div>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <Statistic title="订阅源总数" value={stat.feedCount || 0} />
        </Col>
        <Col span={6}>
          <Statistic title="启用中" value={stat.enabledFeedCount || 0} valueStyle={{ color: '#3f8600' }} />
        </Col>
        <Col span={6}>
          <Statistic title="条目总数" value={stat.itemCount || 0} />
        </Col>
        <Col span={6}>
          <Statistic title="今日新增" value={stat.todayItemCount || 0} valueStyle={{ color: '#cf1322' }} />
        </Col>
      </Row>

      <Space style={{ marginBottom: 16 }} wrap>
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
          style={{ width: 120 }}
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
      </Space>

      <Table
        rowKey="id"
        columns={columns}
        dataSource={dataSource}
        loading={loading}
        pagination={{
          ...pagination,
          showSizeChanger: true,
          showTotal: total => `共 ${total} 个订阅源`
        }}
        onChange={handleTableChange}
        scroll={{ x: 900 }}
      />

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
            <Input placeholder="留空则自动使用 favicon.ico" />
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
