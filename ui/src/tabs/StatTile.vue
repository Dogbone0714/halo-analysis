<script setup lang="ts">
import { computed } from 'vue'
import type { Metric } from '../api'
import { number } from '../format'

const props = withDefaults(defineProps<{ label: string; metric: Metric; format?: (n: number) => string; period: string; points?: boolean }>(), {
  format: number,
})
const delta = computed(() => {
  const { value, previous } = props.metric
  if (previous == null) return { text: '前期資料不足', state: '' }
  if (props.points) {
    // 百分比之間的差距用百分點表示，才不會誤解成相對變化
    const points = Math.round((value - previous) * 100)
    if (!points) return { text: '與前期相同', state: '' }
    return { text: `${points > 0 ? '↑' : '↓'} ${Math.abs(points)} 個百分點`, state: points > 0 ? 'up' : 'down' }
  }
  if (previous === 0) return { text: value ? '前期為 0' : '與前期相同', state: '' }
  const change = Math.round((value / previous - 1) * 100)
  if (!change) return { text: '與前期相同', state: '' }
  return { text: `${change > 0 ? '↑' : '↓'} ${Math.abs(change)}%`, state: change > 0 ? 'up' : 'down' }
})
</script>

<template>
  <div class="ba-stat">
    <span class="ba-muted">{{ label }}</span>
    <strong>{{ format(metric.value) }}</strong>
    <span class="ba-delta" :class="delta.state" :title="metric.previous == null ? '' : `${period}：${format(metric.previous)}`">
      {{ delta.text }}<small v-if="delta.state" class="ba-muted"> 較{{ period }}</small>
    </span>
  </div>
</template>
