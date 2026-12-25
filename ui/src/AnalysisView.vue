<script setup lang="ts">
import { VButton, VCard, VLoading, VPageHeader, VTabbar } from '@halo-dev/components'
import { utils } from '@halo-dev/ui-shared'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AnalysisIcon from './AnalysisIcon.vue'
import { api, type Report } from './api'
import { errorText } from './format'
import AdviceTab from './tabs/AdviceTab.vue'
import AudienceTab from './tabs/AudienceTab.vue'
import DraftTab from './tabs/DraftTab.vue'
import McpTab from './tabs/McpTab.vue'
import OverviewTab from './tabs/OverviewTab.vue'
import PostsTab from './tabs/PostsTab.vue'
import VisitorsTab from './tabs/VisitorsTab.vue'
import './style.css'

const route = useRoute()
const router = useRouter()
const admin = utils.permission.has(['*'])
const tabs = [
  { id: 'overview', label: '總覽' },
  { id: 'posts', label: '文章表現' },
  { id: 'audience', label: '讀者與來源' },
  { id: 'advice', label: '發展建議' },
  { id: 'draft', label: '寫作檢查' },
  // 訪客紀錄含有 IP，只給超級管理員
  ...(admin ? [{ id: 'visitors', label: '訪客紀錄' }, { id: 'mcp', label: 'MCP 串接' }] : []),
]
const ranges = [
  { days: 1, label: '今天' },
  { days: 7, label: '7 天' },
  { days: 30, label: '30 天' },
  { days: 90, label: '90 天' },
  { days: 365, label: '一年' },
]
const tab = computed(() => tabs.find((t) => t.id === route.query.tab)?.id ?? 'overview')
const days = computed(() => ranges.find((r) => r.days === Number(route.query.days))?.days ?? 30)
const usesReport = computed(() => ['overview', 'posts', 'audience'].includes(tab.value))
const set = (query: Record<string, string | number>) => router.replace({ query: { ...route.query, ...query } })

const report = ref<Report>()
const error = ref('')
const loading = ref(false)
let latest = 0

async function load() {
  const current = ++latest
  loading.value = true
  try {
    const result = await api.report(days.value)
    // 快速切換期間時，只採用最後一次的結果
    if (current !== latest) return
    report.value = result
    error.value = ''
  } catch (e) {
    if (current === latest) error.value = errorText(e)
  } finally {
    if (current === latest) loading.value = false
  }
}
watch(days, load, { immediate: true })
</script>

<template>
  <div>
    <VPageHeader title="部落格分析">
      <template #icon><AnalysisIcon /></template>
      <template #actions>
        <VButton v-if="usesReport" :loading="loading" @click="load">重新整理</VButton>
      </template>
    </VPageHeader>
    <div class="ba-root">
      <VCard :body-class="['ba-tabs-body']">
        <VTabbar :active-id="tab" :items="tabs" type="outline" @update:active-id="(id: string | number) => set({ tab: id })" />
      </VCard>

      <div v-if="usesReport" class="ba-toolbar">
        <div class="ba-ranges" role="group" aria-label="分析期間">
          <button v-for="r in ranges" :key="r.days" type="button" :aria-pressed="days === r.days" @click="set({ days: r.days })">{{ r.label }}</button>
        </div>
        <span v-if="report" class="ba-muted">{{ report.from === report.to ? report.to : `${report.from} 至 ${report.to}` }}（台灣時間）</span>
      </div>

      <template v-if="usesReport">
        <div v-if="error" class="ba-alert" role="alert">無法載入報表：{{ error }}<button type="button" class="ba-link" @click="load">再試一次</button></div>
        <VLoading v-else-if="!report" />
        <div v-else :class="{ 'ba-stale': loading }">
          <OverviewTab v-if="tab === 'overview'" :report="report" />
          <PostsTab v-else-if="tab === 'posts'" :report="report" />
          <AudienceTab v-else :report="report" />
        </div>
      </template>
      <AdviceTab v-else-if="tab === 'advice'" />
      <DraftTab v-else-if="tab === 'draft'" />
      <VisitorsTab v-else-if="tab === 'visitors'" />
      <McpTab v-else />
    </div>
  </div>
</template>
