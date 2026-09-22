/**
 * 认证服务
 * 处理用户登录、登出、Token 管理
 */

import { API_BASE } from './backend'

const AUTH_TOKEN_KEY = 'agenticorcha_auth_token'
const AUTH_USER_KEY = 'agenticorcha_auth_user'

/**
 * 获取存储的 token
 */
export function getToken() {
  return localStorage.getItem(AUTH_TOKEN_KEY)
}

/**
 * 设置 token
 */
export function setToken(token) {
  localStorage.setItem(AUTH_TOKEN_KEY, token)
}

/**
 * 移除 token
 */
export function removeToken() {
  localStorage.removeItem(AUTH_TOKEN_KEY)
  localStorage.removeItem(AUTH_USER_KEY)
}

/**
 * 获取存储的用户信息
 */
export function getStoredUser() {
  const userStr = localStorage.getItem(AUTH_USER_KEY)
  if (userStr) {
    try {
      return JSON.parse(userStr)
    } catch {
      return null
    }
  }
  return null
}

// Phase 5 (Plan B): 删掉本地 mock login。
// 真实登录已统一到 home.fipai.cn/login,跨子域 cookie 下发 fip_access_token。
// LoginPage 现在只是个壳: useEffect 跳 home.fipai.cn/login?next=<当前 URL>。
// 老 AUTH_TOKEN_KEY / AUTH_USER_KEY 保留兼容(可能有 stale localStorage),
// getStoredUser 仍读,但 loadCurrentUser() 失败时清掉。

/**
 * 登出
 */
export function logout() {
  removeToken()
}

/**
 * 验证 token（检查是否已登录）
 * @returns {Promise<boolean>}
 */
export async function validateToken() {
  const token = getToken()
  if (!token) return false

  // TODO: 调用后端验证 token
  // 暂时直接返回 true
  return true
}

/**
 * 获取请求头
 * @returns {object}
 */
export function getAuthHeaders() {
  const token = getToken()
  const headers = {
    'Content-Type': 'application/json',
  }
  if (token) {
    headers['Authorization'] = `Bearer ${token}`
  }
  return headers
}
