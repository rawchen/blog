import React, { useState, useEffect, useRef } from 'react'
import { Table, Button, Modal, Form, Input, Select, message, Tag, Popconfirm, Space, Tooltip } from 'antd'
import { CheckOutlined, CloseOutlined, EditOutlined, DeleteOutlined, PlusOutlined, SearchOutlined, ExportOutlined } from '@ant-design/icons'
import { getFriendLinkPage, createFriendLink, updateFriendLink, deleteFriendLink, auditFriendLink } from '../../../api/friendLink'

const statusMap = {
  0: { text: '待审核', color: 'orange' },
  1: { text: '正常', color: 'green' },
  2: { text: '失效', color: 'red' }
}

function FriendLinkList() {
  const [loading, setLoading] = useState(false)
  const [dataSource, setDataSource] = useState([])
  const [pagination, setPagination] = useState({ current: 1, pageSize: 10, total: 0 })
  const [modalVisible, setModalVisible] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [form] = Form.useForm()
  const [keyword, setKeyword] = useState('')
  const searchTimerRef = useRef(null)

  useEffect(() => {
    fetchList()
  }, [])

  const handleKeywordChange = (e) => {
    const value = e.target.value
    setKeyword(value)
    if (searchTimerRef.current) {
      clearTimeout(searchTimerRef.current)
    }
    searchTimerRef.current = setTimeout(() => {
      fetchList(1, pagination.pageSize, value)
    }, 300)
  }

  const fetchList = async (page = 1, size = pagination.pageSize, kw = keyword) => {
    setLoading(true)
    try {
      const params = { page, size }
      if (kw) params.keyword = kw
      const res = await getFriendLinkPage(params)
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

  const handleTableChange = (pagination) => {
    fetchList(pagination.current, pagination.pageSize, keyword)
  }

  const handleAdd = () => {
    setEditingId(null)
    form.resetFields()
    setModalVisible(true)
  }

  const handleEdit = (record) => {
    setEditingId(record.id)
    form.setFieldsValue(record)
    setModalVisible(true)
  }

  const handleDelete = async (id) => {
    try {
      await deleteFriendLink(id)
      message.success('删除成功')
      fetchList(pagination.current, pagination.pageSize)
    } catch (error) {
      // error handled
    }
  }

  const handleAudit = async (id, status, record) => {
    try {
      await auditFriendLink(id, status)
      if (status === 1 && record?.rssUrl) {
        message.success('已通过，已接入RSS订阅源')
      } else {
        message.success(status === 1 ? '已通过' : '已拒绝')
      }
      fetchList(pagination.current, pagination.pageSize)
    } catch (error) {
      // error handled
    }
  }

  const handleSubmit = async () => {
    try {
      const values = await form.validateFields()
      if (editingId) {
        await updateFriendLink({ ...values, id: editingId })
        message.success('更新成功')
      } else {
        await createFriendLink(values)
        message.success('创建成功')
      }
      setModalVisible(false)
      fetchList(pagination.current, pagination.pageSize)
    } catch (error) {
      // error handled
    }
  }

  const columns = [
    {
      title: '序号',
      width: 60,
      render: (_, __, index) => (pagination.current - 1) * pagination.pageSize + index + 1
    },
    {
      title: '网站名称',
      width: 200,
      dataIndex: 'siteName',
      render: (text, record) => (
        <a href={record.siteUrl} target="_blank" rel="noopener noreferrer">{text}</a>
      )
    },
    {
      title: 'Logo',
      dataIndex: 'logo',
      width: 80,
      render: (url) => url ? <img src={url} alt="" style={{ width: 32, height: 32, borderRadius: 4, objectFit: 'cover' }} /> : null
    },
    {
      title: '链接',
      dataIndex: 'siteUrl',
      width: 200,
      ellipsis: true,
      render: (url) => (
          <a href={url} target="_blank" rel="noopener noreferrer">{url}</a>
      )
    },
    { title: '描述', dataIndex: 'description', width: 200, ellipsis: true },
    {
      title: 'RSS订阅',
      dataIndex: 'rssUrl',
      width: 180,
      render: (url, record) => {
        if (!url) {
          return <span style={{ color: '#999' }}>-</span>
        }
        return (
          <Tooltip title={url}>
            <Space size={4}>
              <Tag color="blue">已填写</Tag>
              {record.rssFeedId
                ? <Tag color="green">已接入</Tag>
                : <Tag color="orange">未接入</Tag>}
            </Space>
          </Tooltip>
        )
      }
    },
    { title: '站长', dataIndex: 'ownerName', width: 100 },
    {
      title: '状态',
      dataIndex: 'status',
      width: 80,
      render: (status) => {
        const item = statusMap[status] || { text: '未知', color: 'default' }
        return <Tag color={item.color}>{item.text}</Tag>
      }
    },
    { title: '排序', dataIndex: 'sortOrder', width: 80 },
    {
      title: '申请时间',
      dataIndex: 'createTime',
      width: 180,
      render: (time) => time ? new Date(time).toLocaleString('zh-CN') : '-'
    },
    {
      title: '操作',
      width: 280,
      render: (_, record) => (
        <Space size="small">
          <Tooltip title="在新窗口打开网站">
            <Button
              type="primary"
              size="small"
              icon={<ExportOutlined />}
              onClick={() => window.open(record.siteUrl, '_blank')}
            />
          </Tooltip>
          {record.status === 0 && (
            <>
              <Button
                type="primary"
                size="small"
                style={{ backgroundColor: '#52c41a', borderColor: '#52c41a' }}
                icon={<CheckOutlined />}
                onClick={() => handleAudit(record.id, 1, record)}
              >
                通过
              </Button>
              <Button
                type="primary"
                size="small"
                style={{ backgroundColor: '#fa541c', borderColor: '#fa541c' }}
                icon={<CloseOutlined />}
                onClick={() => handleAudit(record.id, 2, record)}
              >
                拒绝
              </Button>
            </>
          )}
          <Button type="primary" size="small" icon={<EditOutlined />} onClick={() => handleEdit(record)}>编辑</Button>
          <Popconfirm title="确定要删除吗?" onConfirm={() => handleDelete(record.id)}>
            <Button type="primary" size="small" danger icon={<DeleteOutlined />}>删除</Button>
          </Popconfirm>
        </Space>
      )
    }
  ]

  return (
    <div className="friend-link-list">
      <style>{`
        .friend-link-list .ant-table-tbody > tr > td {
          padding: 8px 16px;
        }
        .friend-link-list .ant-table-thead > tr > th {
          padding: 8px 16px;
        }
      `}</style>
      <div style={{ marginBottom: 16, display: 'flex', gap: 12 }}>
        <Input
          placeholder="搜索网站名称/链接/描述"
          prefix={<SearchOutlined />}
          allowClear
          value={keyword}
          style={{ width: 240 }}
          onChange={handleKeywordChange}
        />
        <Button type="primary" icon={<PlusOutlined />} onClick={handleAdd}>新增友链</Button>
      </div>

      <Table
        loading={loading}
        dataSource={dataSource}
        columns={columns}
        rowKey="id"
        pagination={{ ...pagination, showTotal: (total) => `共 ${total} 条` }}
        onChange={handleTableChange}
      />

      <Modal
        title={editingId ? '编辑友链' : '新增友链'}
        open={modalVisible}
        onOk={handleSubmit}
        onCancel={() => setModalVisible(false)}
        width={600}
      >
        <Form form={form} labelCol={{ span: 6 }} wrapperCol={{ span: 16 }}>
          <Form.Item label="网站名称" name="siteName" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item label="网站地址" name="siteUrl" rules={[{ required: true }, { pattern: /^https?:\/\/.*/, message: '请输入有效的网址' }]}>
            <Input />
          </Form.Item>
          <Form.Item label="图标链接" name="logo" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item label="网站描述" name="description">
            <Input.TextArea rows={3} />
          </Form.Item>
          <Form.Item
            label="Feed订阅源"
            name="rssUrl"
            extra="填写后，状态为「正常」时将自动接入RSS订阅源"
            rules={[{ pattern: /^$|^https?:\/\/.*/, message: '请输入有效的 Feed 订阅源地址' }]}
          >
            <Input placeholder="https://example.com/feed.xml" />
          </Form.Item>
          <Form.Item label="站长名称" name="ownerName">
            <Input />
          </Form.Item>
          <Form.Item label="站长邮箱" name="ownerEmail">
            <Input />
          </Form.Item>
          <Form.Item label="状态" name="status" initialValue={1}>
            <Select>
              <Select.Option value={0}>待审核</Select.Option>
              <Select.Option value={1}>正常</Select.Option>
              <Select.Option value={2}>失效</Select.Option>
            </Select>
          </Form.Item>
          <Form.Item label="排序" name="sortOrder" initialValue={0}>
            <Input type="number" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}

export default FriendLinkList
