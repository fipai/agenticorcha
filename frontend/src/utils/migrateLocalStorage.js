/**
 * 一次性 localStorage key 迁移：旧品牌 (aosi/aosi-* / AOSI) → 新品牌 (agenticorcha_*)。
 * 仅在新 key 不存在且旧 key 存在时拷贝，迁移完成后删除旧 key，避免重复刷新时数据被覆盖。
 * 幂等：每次启动都执行，但只在第一次真正写入。
 */

const MIGRATIONS = [
  // zustand persist (value 是 JSON 字符串)
  { from: 'aosi-chat', to: 'agenticorcha-chat' },
  { from: 'aosi-user', to: 'agenticorcha-user' },
  // auth.js (value 是字符串 / JSON 字符串)
  { from: 'aosi_auth_token', to: 'agenticorcha_auth_token' },
  { from: 'aosi_auth_user', to: 'agenticorcha_auth_user' },
  // 可能的拼写变体（早期版本可能用过 aosiAuthToken 之类 camelCase）
  { from: 'aosiAuthToken', to: 'agenticorcha_auth_token' },
  { from: 'aosiAuthUser', to: 'agenticorcha_auth_user' },
]

let ran = false

export function migrateLocalStorage(logger = console) {
  if (ran) return
  ran = true
  if (typeof window === 'undefined' || !window.localStorage) return

  let migrated = 0
  for (const { from, to } of MIGRATIONS) {
    const oldValue = window.localStorage.getItem(from)
    if (oldValue === null) continue
    const newValue = window.localStorage.getItem(to)
    if (newValue !== null) {
      // 新 key 已有数据 → 旧 key 直接删，避免后续 boot 一直误判
      window.localStorage.removeItem(from)
      continue
    }
    try {
      window.localStorage.setItem(to, oldValue)
      window.localStorage.removeItem(from)
      migrated += 1
    } catch (err) {
      logger.warn?.(`localStorage migration failed: ${from} -> ${to}`, err)
    }
  }
  if (migrated > 0) {
    logger.info?.(`migrated ${migrated} localStorage key(s) from aosi-* to agenticorcha_*`)
  }
}