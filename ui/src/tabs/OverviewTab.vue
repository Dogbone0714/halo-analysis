<script setup lang="ts">
import { computed, ref } from 'vue'
import type { Report } from '../api'
import ColumnChart from '../charts/ColumnChart.vue'
import FunnelChart from '../charts/FunnelChart.vue'
import LineChart from '../charts/LineChart.vue'
import PyramidChart from '../charts/PyramidChart.vue'
import { duration, number, percent, shortDate } from '../format'
import Panel from './Panel.vue'
import StatTile from './StatTile.vue'

const props = defineProps<{ report: Report }>()
const o = computed(() => props.report.overview)
const period = computed(() => (props.report.days === 1 ? '昨天同時段' : `前 ${props.report.days} 天`))
const mode = ref<'daily' | 'total' | 'posts'>('daily')
const modes = [
  { id: 'daily', label: '流量' },
  { id: 'total', label: '累計瀏覽' },
  { id: 'posts', label: '累計文章' },
] as const
const table = ref(false)
const chart = computed(() => {
  const r = props.report
  if (mode.value === 'posts') {
    return {
      labels: r.months.map((m) => m.month.replace('-', '/')),
      series: [{ name: '累計文章', values: r.months.map((m) => m.cumulativePosts), color: 'var(--ba-1)' }],
    }
  }
  const labels = r.trend.map((t) => shortDate(t.date))
  return mode.value === 'total'
    ? { labels, series: [{ name: '累計瀏覽', values: r.trend.map((t) => t.cumulativeViews), color: 'var(--ba-1)' }] }
    : {
        labels,
        series: [
          { name: '瀏覽', values: r.trend.map((t) => t.views), color: 'var(--ba-1)' },
          { name: '訪客', values: r.trend.map((t) => t.visitors), color: 'var(--ba-2)' },
        ],
      }
})
const months = computed(() => props.report.months.slice(-24))
</script>

<template>
  <div class="ba-stack">
    <div v-if="!report.trackingSince" class="ba-info">
      <b>統計已就緒，正在等第一位讀者。</b>
      Halo 沒有保存過去每天的流量，所以流量曲線、漏斗與來源會從現在開始累積。你自己登入時的瀏覽不會計入，可以用無痕視窗開一篇文章來測試。
    </div>
    <div v-else-if="report.trackedDays < report.days" class="ba-info">
      從 {{ report.trackingSince }} 開始收集，目前累積 {{ report.trackedDays }} 天，還沒涵蓋所選的 {{ report.days }} 天。
    </div>

    <div class="ba-stats">
      <StatTile label="瀏覽" :metric="o.views" :period="period" />
      <StatTile label="訪客" :metric="o.visitors" :period="period" />
      <StatTile label="造訪" :metric="o.sessions" :period="period" />
      <StatTile label="讀完率" :metric="o.finishRate" :format="percent" points :period="period" />
      <StatTile label="平均停留" :metric="o.averageSeconds" :format="duration" :period="period" />
      <StatTile label="每次造訪瀏覽" :metric="o.viewsPerSession" :format="(n) => `${n.toFixed(1)} 頁`" :period="period" />
      <StatTile label="留言" :metric="o.comments" :period="period" />
      <StatTile label="按讚" :metric="o.upvotes" :period="period" />
    </div>
    <p class="ba-note">
      全站共 {{ number(o.totalPosts) }} 篇公開文章<template v-if="o.scheduledPosts">、{{ o.scheduledPosts }} 篇排程中</template>，Halo 內建計數器累計
      {{ number(o.totalVisits) }} 次瀏覽（計算方式不同，不與上方相加）。
    </p>

    <Panel title="成長曲線">
      <template #actions>
        <div class="ba-segments" role="group" aria-label="曲線內容">
          <button v-for="m in modes" :key="m.id" type="button" :aria-pressed="mode === m.id" @click="mode = m.id">{{ m.label }}</button>
        </div>
      </template>
      <LineChart v-if="chart.labels.length" :labels="chart.labels" :series="chart.series" :area="chart.series.length === 1" label="成長曲線，可用左右方向鍵查看各點數值" />
      <p v-else class="ba-muted">還沒有公開的文章。</p>
      <p v-if="mode !== 'posts' && report.days > 1" class="ba-muted">最後一天是今天，數字還會增加。</p>
      <button type="button" class="ba-link" @click="table = !table">{{ table ? '隱藏數據表' : '查看數據表' }}</button>
      <div v-if="table" class="ba-table ba-scroll">
        <table>
          <thead><tr><th>{{ mode === 'posts' ? '月份' : '時間' }}</th><th v-for="s in chart.series" :key="s.name" class="ba-num">{{ s.name }}</th></tr></thead>
          <tbody>
            <tr v-for="(l, i) in chart.labels" :key="i"><td>{{ l }}</td><td v-for="s in chart.series" :key="s.name" class="ba-num">{{ number(s.values[i]!) }}</td></tr>
          </tbody>
        </table>
      </div>
    </Panel>

    <div class="ba-grid2">
      <Panel title="閱讀漏斗" note="從進站到讀完，每一步留下多少造訪">
        <FunnelChart v-if="report.funnel[0]?.count" :stages="report.funnel" />
        <p v-else class="ba-muted">這段期間還沒有造訪紀錄。</p>
      </Panel>
      <Panel title="內容金字塔" :note="`依${report.pyramid.metric}分層，點一層可看文章`">
        <PyramidChart :pyramid="report.pyramid" />
      </Panel>
    </div>

    <Panel title="發文頻率" note="每月發布的公開文章，最多顯示近 24 個月">
      <ColumnChart v-if="months.length" :labels="months.map((m) => m.month.replace('-', '/'))" :values="months.map((m) => m.posts)" unit="篇" label="每月發文數，可用左右方向鍵查看" />
      <p v-else class="ba-muted">還沒有公開的文章。</p>
    </Panel>
  </div>
</template>
