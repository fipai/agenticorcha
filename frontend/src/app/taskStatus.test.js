import test from 'node:test'
import assert from 'node:assert/strict'
import { isWaitingReview, normalizeExecutionStatus } from './taskStatus.js'

test('normalizes standard runtime statuses for dashboard buckets', () => {
  assert.equal(normalizeExecutionStatus({ recentRuns: [{ status: 'SUCCEEDED' }] }), 'completed')
  assert.equal(normalizeExecutionStatus({ recentRuns: [{ status: 'FAILED' }] }), 'failed')
  assert.equal(normalizeExecutionStatus({ recentRuns: [{ status: 'RUNNING' }] }), 'running')
})

test('recognizes only pending review runs as review work', () => {
  assert.equal(isWaitingReview({ recentRuns: [{ status: 'WAITING_REVIEW' }] }), true)
  assert.equal(isWaitingReview({ recentRuns: [{ status: 'SUCCEEDED' }] }), false)
  assert.equal(isWaitingReview({ status: '待审核' }), true)
})
