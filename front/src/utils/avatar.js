import { useCallback, useEffect, useRef, useState } from 'react'
import Md5 from 'md5'

// 生成 Gravatar 头像地址，size 为图片边长（像素）
export const getAvatarUrl = (email, domain, size = 100) => {
  const hash = email ? Md5(email.toLowerCase()) : 'default'
  const gravatarDomain = domain || 'weavatar.com'
  return `https://${gravatarDomain}/avatar/${hash}?d=mp&s=${size}`
}

/**
 * 鼠标悬停时把头像切换为更高清版本（s=100 -> s=500）。
 * 高清图加载完成后再替换 src，避免切换瞬间出现空白。
 */
export const useHoverAvatar = (normalUrl, hoverUrl) => {
  const [src, setSrc] = useState(normalUrl)
  const pendingRef = useRef(null)

  useEffect(() => {
    setSrc(normalUrl)
  }, [normalUrl])

  useEffect(() => {
    return () => {
      if (pendingRef.current) {
        pendingRef.current.onload = null
        pendingRef.current = null
      }
    }
  }, [])

  const onMouseEnter = useCallback(() => {
    if (!hoverUrl || hoverUrl === src) return
    const img = new Image()
    pendingRef.current = img
    img.onload = () => {
      if (pendingRef.current === img) {
        pendingRef.current = null
        setSrc(hoverUrl)
      }
    }
    img.src = hoverUrl
  }, [hoverUrl, src])

  const onMouseLeave = useCallback(() => {
    if (pendingRef.current) {
      pendingRef.current.onload = null
      pendingRef.current = null
    }
    setSrc(normalUrl)
  }, [normalUrl])

  return { src, onMouseEnter, onMouseLeave }
}
