<script setup lang="ts">
import { computed, ref } from 'vue'
import { number, ticks, useWidth } from '../format'

const props = defineProps<{
  labels: string[]
  series: { name: string; values: number[]; color: string }[]
  area?: boolean
  label: string
}>()

const root = ref<HTMLElement>()
const width = useWidth(root)
const height = 240
const pad = { top: 14, right: 14, bottom: 28, left: 44 }
const hover = ref<number>()

const axis = computed(() => ticks(Math.max(0, ...props.series.flatMap((s) => s.values))))
const top = computed(() => axis.value[axis.value.length - 1]!)
const x = (i: number) =>
  pad.left + (props.labels.length < 2 ? 0.5 : i / (props.labels.length - 1)) * (width.value - pad.left - pad.right)
const y = (v: number) => pad.top + (1 - v / top.value) * (height - pad.top - pad.bottom)
const line = (values: number[]) => values.map((v, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)},${y(v).toFixed(1)}`).join('')
const fill = (values: number[]) => `${line(values)}L${x(values.length - 1)},${y(0)}L${x(0)},${y(0)}Z`
const xLabels = computed(() => {
  const n = props.labels.length
  const step = Math.max(1, Math.ceil(n / Math.max(2, Math.floor(width.value / 90))))
  // 從最新的一天往回等距標示
  return props.labels.map((_, i) => i).filter((i) => (n - 1 - i) % step === 0)
})

function move(e: PointerEvent) {
  const box = root.value!.getBoundingClientRect()
  const ratio = (e.clientX - box.left - pad.left) / (width.value - pad.left - pad.right)
  hover.value = Math.max(0, Math.min(props.labels.length - 1, Math.round(ratio * (props.labels.length - 1))))
}
function key(e: KeyboardEvent) {
  const step = { ArrowLeft: -1, ArrowRight: 1 }[e.key]
  if (!step) return
  e.preventDefault()
  hover.value = Math.max(0, Math.min(props.labels.length - 1, (hover.value ?? props.labels.length - 1) + step))
}
</script>

<template>
  <div>
    <div v-if="series.length > 1" class="ba-legend">
      <span v-for="s in series" :key="s.name"><i class="ba-key" :style="{ background: s.color }" />{{ s.name }}</span>
    </div>
    <div
      ref="root" class="ba-plot" role="img" tabindex="0" :aria-label="label"
      @pointermove="move" @pointerdown="move" @pointerleave="hover = undefined" @blur="hover = undefined" @keydown="key"
    >
      <svg :width="width" :height="height">
        <g v-for="t in axis" :key="t">
          <line :x1="pad.left" :x2="width - pad.right" :y1="y(t)" :y2="y(t)" class="ba-grid" />
          <text :x="pad.left - 8" :y="y(t) + 4" text-anchor="end" class="ba-axis">{{ number(t) }}</text>
        </g>
        <text
          v-for="i in xLabels" :key="i" :x="x(i)" :y="height - 8" class="ba-axis"
          :text-anchor="labels.length > 1 && i === labels.length - 1 ? 'end' : 'middle'"
        >{{ labels[i] }}</text>
        <line v-if="hover !== undefined" :x1="x(hover)" :x2="x(hover)" :y1="pad.top" :y2="y(0)" class="ba-cross" />
        <template v-for="s in series" :key="s.name">
          <path v-if="area" :d="fill(s.values)" :fill="s.color" opacity="0.1" />
          <path :d="line(s.values)" fill="none" :stroke="s.color" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" />
          <circle
            v-if="s.values.length" :cx="x(hover ?? s.values.length - 1)" :cy="y(s.values[hover ?? s.values.length - 1]!)"
            r="4" :fill="s.color" class="ba-dot"
          />
        </template>
      </svg>
      <div
        v-if="hover !== undefined" class="ba-tip"
        :style="{ left: `${Math.min(Math.max(x(hover), 70), width - 70)}px`, top: '0' }"
      >
        <div class="ba-muted">{{ labels[hover] }}</div>
        <div v-for="s in series" :key="s.name">
          <i class="ba-key" :style="{ background: s.color }" /><b>{{ number(s.values[hover]!) }}</b> {{ s.name }}
        </div>
      </div>
    </div>
  </div>
</template>
