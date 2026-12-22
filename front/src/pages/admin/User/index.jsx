import React, { useState, useEffect } from 'react'
import { Table, Button, Tag, message, Popconfirm, Space, Avatar } from 'antd'
import { StopOutlined, PlayCircleOutlined, KeyOutlined, UserOutlined } from '@ant-design/icons'
import { getUserList, updateUserStatus, resetPassword } from '../../../api/user'
import { useSelector } from 'react-redux'
import { getAvatarUrl, useHoverAvatar } from '../../../utils/avatar'

// 用户头像：悬停时切换为更高清版本（s=100 -> s=500）
function UserAvatar({ email, domain }) {
  const normalUrl = email ? getAvatarUrl(email, domain) : null
  const hoverUrl = email ? getAvatarUrl(email, domain, 500) : null
  const { src, onMouseEnter, onMouseLeave } = useHoverAvatar(normalUrl, hoverUrl)

  if (!email) {
    return <Avatar icon={<UserOutlined />} size={32} />
  }

  return (
    <span onMouseEnter={onMouseEnter} onMouseLeave={onMouseLeave} style={{ display: 'inline-block' }}>
      <Avatar src={src} size={32} />
    </span>
  )
}

function UserList() {
  const [loading, setLoading] = useState(false)
  const [dataSource, setDataSource] = useState([])
  const [pagination, setPagination] = useState({ current: 1, pageSize: 10, total: 0 })
  const siteConfig = useSelector(state => state.siteConfig.data) || {}

  useEffect(() => {
    fetchList()
  }, [pagination.current])

  const fetchList = async () => {
    setLoading(true)
    try {
      const res = await getUserList({ current: pagination.current, size: pagination.pageSize })
      setDataSource(res.data.records || [])
      setPagination({ ...pagination, total: res.data.total })
    } finally {
      setLoading(false)
    }
  }

  const handleStatus = async (id, status) => {
    try {
      await updateUserStatus(id, status)
      message.success('更新成功')
      fetchList()
    } catch (error) {
      // error handled
    }
  }

  const handleResetPassword = async (id) => {
    try {
      await resetPassword(id)
      message.success('密码已重置为: 123456')
    } catch (error) {
      // error handled
    }
  }

  const columns = [
    {
      title: '序号',
      width: 80,
      render: (_, __, index) => (pagination.current - 1) * pagination.pageSize + index + 1
    },
    {
      title: '头像',
      dataIndex: 'email',
      width: 70,
      render: (email) => (
        <UserAvatar email={email} domain={siteConfig.gravatarDomain} />
      )
    },
    { title: '用户名', dataIndex: 'username', width: 120 },
    { title: '昵称', dataIndex: 'nickname', width: 120 },
    { title: '邮箱', dataIndex: 'email', width: 200 },
    { title: '手机', dataIndex: 'phone', width: 120 },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (status) => (
        <Tag color={status === 1 ? 'success' : 'error'}>
          {status === 1 ? '正常' : '禁用'}
        </Tag>
      )
    },
    { title: '注册时间', dataIndex: 'createTime', width: 180 },
    {
      title: '操作',
      width: 200,
      render: (_, record) => (
        <Space>
          <Button
            type="primary"
            size="small"
            icon={record.status === 1 ? <StopOutlined /> : <PlayCircleOutlined />}
            onClick={() => handleStatus(record.id, record.status === 1 ? 0 : 1)}
          >
            {record.status === 1 ? '禁用' : '启用'}
          </Button>
          <Popconfirm title="确定要重置密码吗?" onConfirm={() => handleResetPassword(record.id)}>
            <Button type="primary" size="small" icon={<KeyOutlined />}>重置密码</Button>
          </Popconfirm>
        </Space>
      )
    }
  ]

  return (
    <Table
      loading={loading}
      dataSource={dataSource}
      columns={columns}
      rowKey="id"
      pagination={{
        ...pagination,
        showTotal: (total) => `共 ${total} 条`,
        onChange: (page) => setPagination({ ...pagination, current: page })
      }}
    />
  )
}

export default UserList
