import React, { useState, useMemo, Suspense } from 'react'
import { Layout, Menu, Dropdown, Avatar, message } from 'antd'
import {
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  DashboardOutlined,
  FolderOutlined,
  TagsOutlined,
  CommentOutlined,
  UserOutlined,
  LinkOutlined,
  SettingOutlined,
  LogoutOutlined,
  EditOutlined,
  OrderedListOutlined,
  BookOutlined,
  ToolOutlined,
  FileTextOutlined,
  GithubOutlined,
  AuditOutlined,
  LoginOutlined,
  ProfileOutlined,
  GlobalOutlined,
  HomeOutlined,
  ClockCircleOutlined,
  LockOutlined,
  NotificationOutlined
} from '@ant-design/icons'
import { Outlet, useNavigate, useLocation } from 'react-router-dom'
import { useSelector, useDispatch } from 'react-redux'
import { clearAuth } from '../../store/modules/auth'
import { logout } from '../../api/auth'
import { getAvatarUrl, useHoverAvatar } from '../../utils/avatar'
import SimpleBar from 'simplebar-react'
import 'simplebar-react/dist/simplebar.min.css'
import './index.css'

const { Header, Sider, Content } = Layout

function AdminLayout() {
  const [collapsed, setCollapsed] = useState(false)
  const navigate = useNavigate()
  const location = useLocation()
  const dispatch = useDispatch()
  const { userInfo } = useSelector(state => state.auth)
  const siteConfig = useSelector(state => state.siteConfig.data) || {}
  const gravatarDomain = siteConfig.gravatarDomain

  // 获取用户头像（使用邮箱生成Gravatar）
  const userAvatar = userInfo?.email ? getAvatarUrl(userInfo.email, gravatarDomain) : null
  // 悬停时使用更高清的头像（s=500）
  const userAvatarHover = userInfo?.email ? getAvatarUrl(userInfo.email, gravatarDomain, 500) : null
  const {
    src: avatarSrc,
    onMouseEnter: avatarMouseEnter,
    onMouseLeave: avatarMouseLeave
  } = useHoverAvatar(userAvatar, userAvatarHover)

  const menuItems = [
    { key: '/admin', icon: <DashboardOutlined />, label: '仪表盘' },
    {
      key: 'blog',
      icon: <BookOutlined />,
      label: '博客管理',
      children: [
        { key: '/admin/article/add', icon: <EditOutlined />, label: '写文章' },
        { key: '/admin/article/list', icon: <OrderedListOutlined />, label: '文章管理' },
        { key: '/admin/page', icon: <FileTextOutlined />, label: '独立页面' }
      ]
    },
    { key: '/admin/category', icon: <FolderOutlined />, label: '分类管理' },
    { key: '/admin/tag', icon: <TagsOutlined />, label: '标签管理' },
    { key: '/admin/comment', icon: <CommentOutlined />, label: '评论管理' },
    { key: '/admin/friend', icon: <LinkOutlined />, label: '友链管理' },
    { key: '/admin/rss', icon: <NotificationOutlined />, label: 'RSS订阅' },
    { key: '/admin/schedule', icon: <ClockCircleOutlined />, label: '任务管理' },
    { key: '/admin/user', icon: <UserOutlined />, label: '用户管理' },
    {
      key: 'log',
      icon: <AuditOutlined />,
      label: '日志管理',
      children: [
        { key: '/admin/log/login', icon: <LoginOutlined />, label: '登录日志' },
        { key: '/admin/log/operation', icon: <ProfileOutlined />, label: '操作日志' },
        { key: '/admin/log/task', icon: <ClockCircleOutlined />, label: '任务日志' },
        { key: '/admin/log/access', icon: <GlobalOutlined />, label: '访问日志' }
      ]
    },
    { key: '/admin/setting', icon: <SettingOutlined />, label: '网站设置' },
    { key: '/admin/profile', icon: <LockOutlined />, label: '个人设置' },
    { key: '/admin/tool', icon: <ToolOutlined />, label: '工具库' }
  ]

  // 获取当前选中的菜单key
  const selectedKey = useMemo(() => {
    const path = location.pathname
    // 仪表盘
    if (path === '/admin' || path === '/admin/dashboard') {
      return '/admin'
    }
    // 编辑文章时选中文章管理
    if (path.startsWith('/admin/article/edit/')) {
      return '/admin/article/list'
    }
    return path
  }, [location.pathname])

  // 默认展开博客管理菜单，日志管理菜单默认收起
  const defaultOpenKeys = useMemo(() => {
    return ['blog']
  }, [])

  const handleMenuClick = ({ key }) => navigate(key)

  const handleLogout = async () => {
    try {
      await logout()
    } catch (error) {
      // ignore
    }
    dispatch(clearAuth())
    message.success('退出成功')
    navigate('/admin/login')
  }

  const userMenuItems = [
    {
      key: 'github',
      icon: <GithubOutlined />,
      label: 'GitHub',
      onClick: () => window.open('http://github.com/rawchen/blog', '_blank')
    },
    {
      key: 'logout',
      icon: <LogoutOutlined />,
      label: '退出登录',
      onClick: handleLogout
    }
  ]

  return (
    <Layout className={`admin-layout ${collapsed ? 'sider-collapsed' : ''}`} data-theme="light">
      <Sider trigger={null} collapsible collapsed={collapsed}>
        <div className="logo" onClick={() => window.location.reload()} style={{ cursor: 'pointer' }}>{collapsed ? 'BLOG' : '博客管理系统'}</div>
        <SimpleBar className="admin-sider-scrollbar">
          <Menu
            theme="dark"
            mode="inline"
            selectedKeys={[selectedKey]}
            defaultOpenKeys={defaultOpenKeys}
            items={menuItems}
            onClick={handleMenuClick}
          />
        </SimpleBar>
      </Sider>
      <Layout>
        <Header className="header">
          {React.createElement(collapsed ? MenuUnfoldOutlined : MenuFoldOutlined, {
            className: 'trigger',
            onClick: () => setCollapsed(!collapsed)
          })}
          <div className="header-right">
            <a href="/" target="_blank" className="home-link" title="访问前台主页">
              <HomeOutlined />
            </a>
            <div className="user-info">
              <Dropdown menu={{ items: userMenuItems }}>
                <div style={{ cursor: 'pointer' }}>
                  <span
                    onMouseEnter={avatarMouseEnter}
                    onMouseLeave={avatarMouseLeave}
                    style={{ display: 'inline-block' }}
                  >
                    <Avatar icon={<UserOutlined />} src={avatarSrc} />
                  </span>
                  <span style={{ marginLeft: 8 }}>{userInfo?.nickname || userInfo?.username}</span>
                </div>
              </Dropdown>
            </div>
          </div>
        </Header>
        <Content className="admin-content">
          <Suspense fallback={null}>
            <Outlet />
          </Suspense>
        </Content>
      </Layout>
    </Layout>
  )
}

export default AdminLayout
