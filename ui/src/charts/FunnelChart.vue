<script setup lang="ts">
import { computed } from 'vue'
import { number, percent } from '../format'
import type { Report } from '../api'

const props = defineProps<{ stages: Report['funnel'] }>()
const total = computed(() => props.stages[0]?.count ?? 0)
const rows = computed(() =>
  props.stages.map((s, i) => {
    const previous = i ? props.stages[i - 1]!.count : s.count
    const next = props.stages[i + 1]?.count ?? s.count
    const w = (n: number) => (total.value ? (n / total.value) * 100 : 0)
    return {
      ...s,
      share: total.value ? s.count / total.value : 0,
      lost: previous - s.count,
      lostRate: previous ? 1 - s.count / previous : 0,
      top: w(s.count),
      bottom: w(next),
    }
  }),
)
const worst = computed(() => {
  const list = rows.value.slice(1).filter((r) => r.lost > 0)
  return list.length ? list.reduce((a, b) => (b.lostRate > a.lostRate ? b : a)).name : ''
})
/** 上寬下窄的梯形，下緣等於下一層的寬度。 */
const shape = (top: number, bottom: number) => {
  const a = Math.max(top, 1)
  const b = Math.max(bottom, 1)
  return `polygon(${50 - a / 2}% 0, ${50 + a / 2}% 0, ${50 + b / 2}% 100%, ${50 - b / 2}% 100%)`
}
</script>

<template>
  <ol class="ba-funnel">
    <li v-for="(r, i) in rows" :key="r.name" tabindex="0" :title="r.description">
      <div class="ba-funnel-label">
        <b>{{ r.name }}</b>
        <span class="ba-muted">{{ r.description }}</span>
      </div>
      <div class="ba-funnel-shape"><div :style="{ clipPath: shape(r.top, r.bottom), background: `var(--ba-step-${i + 1})` }" /></div>
      <div class="ba-funnel-value">
        <b>{{ number(r.count) }}</b>
        <span class="ba-muted">{{ percent(r.share) }}</span>
        <span v-if="i && r.lost" class="ba-muted" :class="{ 'ba-worst': r.name === worst }">
          {{ r.name === worst ? '流失最多，' : '' }}少 {{ percent(r.lostRate) }}
        </span>
      </div>
    </li>
  </ol>
</template>
