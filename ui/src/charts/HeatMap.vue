<script setup lang="ts">
import { computed, ref } from 'vue'

const props = defineProps<{ hours: number[][] }>()
const days = ['一', '二', '三', '四', '五', '六', '日']
const max = computed(() => Math.max(0, ...props.hours.flat()))
const active = ref<{ d: number; h: number }>()
const color = (n: number) =>
  n === 0 ? 'var(--ba-empty)' : `color-mix(in oklab, var(--ba-heat-high) ${Math.round((n / max.value) * 100)}%, var(--ba-heat-low))`
</script>

<template>
  <p v-if="!max" class="ba-muted">這段期間還沒有資料。</p>
  <div v-else>
    <div class="ba-heat" role="img" aria-label="各星期與時段的瀏覽次數" @pointerleave="active = undefined">
      <template v-for="(row, d) in hours" :key="d">
        <span class="ba-axis-text">{{ days[d] }}</span>
        <span
          v-for="(n, h) in row" :key="h" class="ba-cell" :style="{ background: color(n) }"
          @pointerenter="active = { d, h }" @pointerdown="active = { d, h }"
        />
      </template>
      <span />
      <span v-for="h in 24" :key="h" class="ba-axis-text">{{ (h - 1) % 6 === 0 ? h - 1 : '' }}</span>
    </div>
    <p class="ba-note" aria-live="polite">
      <template v-if="active">星期{{ days[active.d] }} {{ active.h }}:00–{{ active.h + 1 }}:00，{{ hours[active.d]![active.h] }} 次瀏覽</template>
      <template v-else>顏色與底色對比越強，代表瀏覽越多。移到格子上可看次數。</template>
    </p>
  </div>
</template>
