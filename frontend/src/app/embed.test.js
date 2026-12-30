import test from 'node:test'
import assert from 'node:assert/strict'
import { inIframe, isEmbeddedSearch, isEmbedded, shellTargetOrigin, postToShell } from './embed.js'

function fakeWindow({ framed = false, search = '', ancestorOrigins = null } = {}) {
  const posted = []
  const win = {
    self: {},
    top: framed ? {} : null,
    location: { search, ancestorOrigins },
    parent: { postMessage: (message, target) => posted.push({ message, target }) },
  }
  if (!framed) win.top = win.self
  win.__posted = posted
  return win
}

test('detects being framed', () => {
  assert.equal(inIframe(fakeWindow({ framed: true })), true)
  assert.equal(inIframe(fakeWindow()), false)
})

test('a cross-origin parent that throws on access still counts as framed', () => {
  const win = fakeWindow()
  Object.defineProperty(win, 'top', {
    get() {
      throw new Error('cross-origin')
    },
  })
  assert.equal(inIframe(win), true)
})

test('embed=1 marks embedded even outside an iframe', () => {
  assert.equal(isEmbeddedSearch('?embed=1', false), true)
  assert.equal(isEmbeddedSearch('?tab=2', false), false)
  assert.equal(isEmbeddedSearch('', false), false)
})

test('framed counts as embedded even after in-frame navigation drops embed=1', () => {
  // iframe 里点进 /tasks/reviews，query 没了 —— 不能因此画回自己的侧栏。
  assert.equal(isEmbedded(fakeWindow({ framed: true, search: '' })), true)
  assert.equal(isEmbedded(fakeWindow({ framed: true, search: '?page=2' })), true)
  assert.equal(isEmbedded(fakeWindow({ search: '' })), false)
})

test('posts to the nearest ancestor origin when the browser exposes it', () => {
  const win = fakeWindow({ framed: true, ancestorOrigins: ['https://home.fipai.cn'] })
  postToShell({ type: 'fip:nav', pathname: '/tasks' }, win)
  assert.deepEqual(win.__posted, [
    { message: { type: 'fip:nav', pathname: '/tasks' }, target: 'https://home.fipai.cn' },
  ])
})

test('falls back to wildcard target when ancestorOrigins is unavailable', () => {
  const win = fakeWindow({ framed: true })
  postToShell({ type: 'fip:auth-required' }, win)
  assert.equal(win.__posted[0].target, '*')
})

test('never posts when not framed', () => {
  const win = fakeWindow()
  postToShell({ type: 'fip:auth-required' }, win)
  assert.deepEqual(win.__posted, [])
})

test('shellTargetOrigin prefers the first ancestor', () => {
  assert.equal(shellTargetOrigin(fakeWindow({ ancestorOrigins: ['https://home.fipai.cn', 'https://x'] })), 'https://home.fipai.cn')
  assert.equal(shellTargetOrigin(fakeWindow({ ancestorOrigins: [] })), '*')
})
