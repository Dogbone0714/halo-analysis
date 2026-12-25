<script setup lang="ts">
import { computed, ref } from 'vue'
import type { Group, PostStat, Report } from '../api'
import BarList from '../charts/BarList.vue'
import { date, duration, number, percent } from '../format'
import Panel from './Panel.vue'

const props = defineProps<{ report: Report }>()
type Key = 'views' | 'visitors' | 'finishRate' | 'averageSeconds' | 'comments' | 'upvotes' | 'totalVisits' | 'publishTime'
const columns: { key: Key; label: string; text: (p: PostStat) => string }[] = [
  { key: 'views', label: '瀏覽', text: (p) => number(p.views) },
  { key: 'visitors', label: '訪客', text: (p) => number(p.visitors) },
  { key: 'finishRate', label: '讀完率', text: (p) => (p.finishRate == null ? '—' : percent(p.finishRate)) },
  { key: 'averageSeconds', label: '平均停留', text: (p) => (p.views ? duration(p.averageSeconds) : '—') },
  { key: 'comments', label: '留言', text: (p) => number(p.comments) },
  { key: 'upvotes', label: '按讚', text: (p) => number(p.upvotes) },
  { key: 'totalVisits', label: 'Halo 累計', text: (p) => number(p.totalVisits) },
  { key: 'publishTime', label: '發布日期', text: (p) => date(p.publishTime) },
]
const keyword = ref('')
const sort = ref<Key>(props.report.overview.views.value ? 'views' : 'totalVisits')
const descending = ref(true)
const limit = ref(20)
const rows = computed(() => {
  const k = keyword.value.trim().toLowerCase()
  const value = (p: PostStat) => p[sort.value] ?? -1
  return props.report.posts
    .filter((p) => !k || p.title.toLowerCase().includes(k) || p.categories.some((c) => c.toLowerCase().includes(k)))
    .sort((a, b) => {
      const x = value(a)
      const y = value(b)
      return (x < y ? 1 : x > y ? -1 : 0) * (descending.value ? 1 : -1)
    })
})
function by(key: Key) {
  descending.value = sort.value === key ? !descending.value : true
  sort.value = key
}
const daily = (groups: Group[]) =>
  groups.filter((g) => g.dailyVisits > 0).map((g) => ({ name: `${g.name}（${g.posts} 篇）`, count: g.dailyVisits })).sort((a, b) => b.count - a.count)
</script>

<template>
  <div class="ba-stack">
    <Panel title="文章排行" :note="`共 ${rows.length} 篇，點欄位名稱可排序`">
      <template #actions><input v-model="keyword" class="ba-input" type="search" placeholder="搜尋標題或分類" aria-label="搜尋標題或分類" /></template>
      <div class="ba-table">
        <table>
          <thead>
            <tr>
              <th>文章</th>
              <th v-for="c in columns" :key="c.key" class="ba-num" :aria-sort="sort === c.key ? (descending ? 'descending' : 'ascending') : 'none'">
                <button type="button" @click="by(c.key)">{{ c.label }}{{ sort === c.key ? (descending ? ' ↓' : ' ↑') : '' }}</button>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="p in rows.slice(0, limit)" :key="p.name">
              <td class="ba-title"><a :href="p.permalink" target="_blank" rel="noopener">{{ p.title }}</a><small class="ba-muted">{{ p.categories.join('、') }}</small></td>
              <td v-for="c in columns" :key="c.key" class="ba-num">{{ c.text(p) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <button v-if="rows.length > limit" type="button" class="ba-link" @click="limit += 50">顯示更多</button>
    </Panel>
    <div class="ba-grid2">
      <Panel title="分類表現" note="平均每篇每天的累計瀏覽，不含發布未滿 14 天的文章">
        <BarList :items="daily(report.categories)" :format="(n) => n.toFixed(2)" :share="false" empty="還沒有發布滿 14 天、可以比較的文章。" />
      </Panel>
      <Panel title="標籤表現" note="平均每篇每天的累計瀏覽，不含發布未滿 14 天的文章">
        <BarList :items="daily(report.tags)" :format="(n) => n.toFixed(2)" :share="false" empty="還沒有發布滿 14 天、可以比較的文章。" />
      </Panel>
    </div>
  </div>
</template>
