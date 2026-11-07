import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../utils/feedback', () => ({
  confirmAction: vi.fn().mockResolvedValue(true),
  notifySuccess: vi.fn(),
  notifyInfo: vi.fn(),
  notifyWarning: vi.fn()
}))

vi.mock('../api/career', () => ({
  getCareerCapabilities: vi.fn().mockResolvedValue([]),
  getCareerDirections: vi.fn().mockResolvedValue({
    families: [{ code: 'TECH', name: '技术研发', directions: [{ code: 'FULLSTACK', name: '全栈开发' }] }]
  }),
  getCareerMetrics: vi.fn().mockResolvedValue({
    days: 30,
    page_views: 10,
    page_users: 5,
    picker_views: 4,
    report_generates: 2,
    optimize_starts: 1,
    applications: 1,
    feedbacks: 1,
    picker_rate: 40,
    report_rate: 50,
    optimize_rate: 50,
    application_rate: 50,
    directions: [],
    daily: []
  }),
  getCareerTask: vi.fn().mockResolvedValue({
    id: 'market-1',
    status: 'SUCCESS',
    total: 12,
    processed: 12,
    succeeded: 12,
    failed: 0,
    message: '完成'
  }),
  getJobCluster: vi.fn(),
  listJobClusters: vi.fn().mockResolvedValue({
    items: Array.from({ length: 50 }, (_, index) => ({
      id: index + 1,
      canonical_title: `岗位 ${index + 1}`,
      family_code: 'TECH',
      family_name: '技术研发',
      direction_code: 'FULLSTACK',
      direction_name: '全栈开发',
      sample_count: 12,
      core_count: 3,
      important_count: 2,
      confidence: 0.9,
      last_seen_at: '2026-11-06T10:00:00'
    })),
    total: 120
  }),
  mergeCareerAlias: vi.fn(),
  mergeJobCluster: vi.fn(),
  splitJobCluster: vi.fn(),
  startCareerExtractionRebuild: vi.fn().mockResolvedValue({ id: 'extraction-1' }),
  startCareerRebuild: vi.fn().mockResolvedValue({ id: 'market-1' }),
  updateCareerSample: vi.fn(),
  updateJobCluster: vi.fn()
}))

import CareerView from './CareerView.vue'
import * as careerApi from '../api/career'
import { setProfile } from '../stores/auth'

function mountView() {
  setProfile({ id: '1', permissions: ['career.read', 'career.manage'] })
  return mount(CareerView, { attachTo: document.body, global: { plugins: [ElementPlus] } })
}

describe('CareerView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    window.confirm = vi.fn(() => true)
  })

  it('shows paginated clusters and loads the next page with offset', async () => {
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.findAll('tbody tr')).toHaveLength(50)
    expect(wrapper.text()).toContain('120')

    const next = wrapper.find('.btn-next')
    expect(next.exists()).toBe(true)
    await next.trigger('click')
    await flushPromises()

    expect(careerApi.listJobClusters).toHaveBeenLastCalledWith(expect.objectContaining({
      limit: 50,
      offset: 50
    }))
    wrapper.unmount()
  })

  it('starts the async rebuild and shows completion', async () => {
    const wrapper = mountView()
    await flushPromises()

    const rebuild = wrapper.findAll('button').find((button) => button.text() === '重建统计')
    expect(rebuild).toBeTruthy()
    await rebuild.trigger('click')
    await flushPromises()

    expect(careerApi.startCareerRebuild).toHaveBeenCalledTimes(1)
    expect(careerApi.getCareerTask).toHaveBeenCalledWith('market-1')
    expect(wrapper.text()).toContain('公共岗位库完成')
    expect(wrapper.text()).toContain('12/12')
    wrapper.unmount()
  })
})
