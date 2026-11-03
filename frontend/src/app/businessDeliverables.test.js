import test from 'node:test'
import assert from 'node:assert/strict'
import { buildBusinessDeliverablesQuery } from '../services/taskCenterQuery.js'

test('builds paged business deliverable filters without empty values', () => {
  assert.equal(
    buildBusinessDeliverablesQuery({ page: 2, pageSize: 12, type: 'REPORT', keyword: '销售日报' }),
    '/admin/api/v1/business-deliverables?page=2&pageSize=12&type=REPORT&keyword=%E9%94%80%E5%94%AE%E6%97%A5%E6%8A%A5'
  )
})
