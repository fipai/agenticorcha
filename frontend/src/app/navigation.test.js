import test from 'node:test'
import assert from 'node:assert/strict'
import { navigation, accountCenterUrl } from './navigation.js'

test('exposes the four product modules in task-first order', () => {
  assert.deepEqual(
    navigation.map((section) => section.key),
    ['task-center', 'capabilities', 'monitoring', 'platform']
  )
  assert.equal(navigation[0].items[0].path, '/tasks')
})

test('does not duplicate account master data in the product menu', () => {
  const labels = navigation.flatMap((section) => section.items.map((item) => item.label))
  assert.equal(labels.includes('用户管理'), false)
  assert.equal(labels.includes('租户管理'), false)
  assert.equal(typeof accountCenterUrl, 'string')
})

test('routes capability configuration through the unified capabilities namespace', () => {
  const capabilities = navigation.find((section) => section.key === 'capabilities')
  assert.deepEqual(
    capabilities.items.slice(0, 3).map((item) => item.path),
    ['/capabilities/agents', '/capabilities/skills', '/capabilities/resources']
  )
})
