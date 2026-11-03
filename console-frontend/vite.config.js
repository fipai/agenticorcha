import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { readdirSync, statSync } from 'node:fs'
import { join, relative, sep } from 'node:path'

// iCloud 同步会在源目录里造出 "Foo 2.jsx" 这样的冲突副本（" 2" 追加在原文件名后）。
// 这些副本不会被任何模块 import，正常情况下不会进 bundle；但两件事必须挡住：
//   1. iCloud 可能在我改完源码后把旧内容还原成副本，产物就会悄悄变回旧代码；
//   2. 一旦有任何 import 指到副本上，旧代码会被静默编进产物。
// 所以：构建开始时扫一遍源目录并告警；真被引用时直接报错而不是降级。
const ICLOUD_CONFLICT_RE = /(?:^|\/)([^/ ]+) \d+\.[^/]+$/

function listICloudCopies(root, dir = root, acc = []) {
  let entries
  try {
    entries = readdirSync(dir)
  } catch {
    return acc
  }
  for (const name of entries) {
    if (name === 'node_modules' || name === 'dist') continue
    const full = join(dir, name)
    let st
    try {
      st = statSync(full)
    } catch {
      continue
    }
    if (st.isDirectory()) {
      listICloudCopies(root, full, acc)
    } else if (ICLOUD_CONFLICT_RE.test(name)) {
      acc.push(relative(root, full).split(sep).join('/'))
    }
  }
  return acc
}

function excludeICloudConflictCopies(srcRoot) {
  return {
    name: 'fip:exclude-icloud-conflict-copies',
    enforce: 'pre',
    buildStart() {
      const copies = listICloudCopies(srcRoot)
      if (copies.length) {
        this.warn(
          `源目录里发现 ${copies.length} 个 iCloud 冲突副本（文件名带 " 数字."）：` +
            `${copies.slice(0, 10).join(', ')}${copies.length > 10 ? ' …' : ''}。` +
            '它们没有被打进产物，但 iCloud 可能已把同名源文件还原成旧内容，请核对 git diff。'
        )
      }
    },
    resolveId(source, importer) {
      if (!importer) return null
      const base = source.split('/').pop() || ''
      if (ICLOUD_CONFLICT_RE.test(base)) {
        throw new Error(
          `[iCloud 冲突副本] ${importer} 引用了 "${source}"。` +
            '这是 iCloud 同步产生的副本，请改引用干净文件并删除副本。'
        )
      }
      return null
    },
  }
}

// Console 前端 dev proxy 全部指向 Java 后端 (8088) — prod 部署时由 nginx 同源
// /admin/api/* 路由,这里只用于本地烟测.
// base: '/admin/' — 让 build 出来的 HTML/JS/CSS 引用都带 /admin/ 前缀,
// 否则 prod 部署到 orcha.fipai.cn/admin/ 时浏览器会请求 /assets/...
// (撞用户面 orcha SPA 的资源路径)
export default defineConfig({
  base: '/admin/',
  plugins: [react(), excludeICloudConflictCopies(new URL('./src', import.meta.url).pathname)],
  server: {
    port: 3001,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8088',
        changeOrigin: true,
      },
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: true,
  },
})
