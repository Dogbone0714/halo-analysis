<script setup lang="ts">
import { computed, ref } from 'vue'
import { number, ticks, useWidth } from '../format'

const props = defineProps<{ labels: string[]; values: number[]; unit: string; label: string }>()
const root = ref<HTMLElement>()
const width = useWidth(root)
const height = 240
const pad = { top: 14, right: 8, bottom: 28, left: 36 }
const hover = ref<number>()
const axis = computed(() => ticks(Math.max(0, ...props.values)))
const band = computed(() => (width.value - pad.left - pad.right) / Math.max(1, props.values.length))
const bar = computed(() => Math.max(1, Math.min(24, band.value - 2)))
const y = (v: number) => pad.top + (1 - v / axis.value[axis.value.length - 1]!) * (height - pad.top - pad.bottom)
const cx = (i: number) => pad.left + band.value * (i + 0.5)
const every = computed(() => Math.max(1, Math.ceil(64 / band.value)))
function path(i: number) {
  const v = props.values[i]!
  const l = cx(i) - bar.value / 2
  const r = l + bar.value
  const t = y(v)
  const b = y(0)
  const c = Math.min(4, bar.value / 2, b - t)
  return `M${l},${b}V${t + c}Q${l},${t} ${l + c},${t}H${r - c}Q${r},${t} ${r},${t + c}V${b}Z`
}
function key(e: KeyboardEvent) {
  const step = { ArrowLeft: -1, ArrowRight: 1 }[e.key]
  if (!step) return
  e.preventDefault()
  hover.value = Math.max(0, Math.min(props.values.length - 1, (hover.value ?? props.values.length) + step))
}
</script>

<template>
  <div
    ref="root" class="ba-plot" role="img" tabindex="0" :aria-label="label"
    @pointerleave="hover = undefined" @blur="hover = undefined" @keydown="key"
  >
    <svg :width="width" :height="height">
      <g v-for="t in axis" :key="t">
        <line :x1="pad.left" :x2="width - pad.right" :y1="y(t)" :y2="y(t)" class="ba-grid" />
        <text :x="pad.left - 8" :y="y(t) + 4" text-anchor="end" class="ba-axis">{{ number(t) }}</text>
      </g>
      <g v-for="(v, i) in values" :key="i" @pointerenter="hover = i" @pointerdown="hover = i">
        <rect :x="cx(i) - band / 2" :y="pad.top" :width="band" :height="height - pad.top - pad.bottom" fill="transparent" />
        <path v-if="v > 0" :d="path(i)" fill="var(--ba-1)" :opacity="hover === undefined || hover === i ? 1 : 0.45" />
        <text
          v-if="(values.length - 1 - i) % every === 0 && cx(i) > pad.left + 20" :x="Math.min(cx(i), width - 26)" :y="height - 8"
          text-anchor="middle" class="ba-axis"
        >{{ labels[i] }}</text>
      </g>
    </svg>
    <div v-if="hover !== undefined" class="ba-tip" :style="{ left: `${Math.min(Math.max(cx(hover), 60), width - 60)}px`, top: '0' }">
      <div class="ba-muted">{{ labels[hover] }}</div>
      <b>{{ number(values[hover]!) }}</b> {{ unit }}
    </div>
  </div>
</template>
