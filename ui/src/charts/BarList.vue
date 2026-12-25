<script setup lang="ts">
import { computed, ref } from 'vue'
import { number, percent } from '../format'

const props = withDefaults(
  defineProps<{ items: { name: string; count: number }[]; limit?: number; format?: (n: number) => string; share?: boolean; empty?: string }>(),
  { limit: 8, format: number, share: true, empty: '這段期間還沒有資料。' },
)
const all = ref(false)
const total = computed(() => props.items.reduce((s, i) => s + i.count, 0))
const max = computed(() => Math.max(...props.items.map((i) => i.count), 0) || 1)
const shown = computed(() => (all.value ? props.items : props.items.slice(0, props.limit)))
</script>

<template>
  <p v-if="!items.length" class="ba-muted">{{ empty }}</p>
  <div v-else class="ba-bars">
    <div v-for="i in shown" :key="i.name" :title="`${i.name}：${format(i.count)}`">
      <span class="ba-bar-name">{{ i.name }}</span>
      <span class="ba-bar-track"><span :style="{ width: `${(i.count / max) * 100}%` }" /></span>
      <span class="ba-num">{{ format(i.count) }}<small v-if="share" class="ba-muted">{{ percent(i.count / total) }}</small></span>
    </div>
    <button v-if="items.length > limit" type="button" class="ba-link" @click="all = !all">
      {{ all ? '收合' : `顯示全部 ${items.length} 項` }}
    </button>
  </div>
</template>
