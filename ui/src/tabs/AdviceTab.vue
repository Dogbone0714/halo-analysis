<script setup lang="ts">
import { VLoading } from '@halo-dev/components'
import { computed, onMounted, ref } from 'vue'
import { api, type Advices } from '../api'
import { errorText } from '../format'
import Panel from './Panel.vue'

const data = ref<Advices>()
const error = ref('')
const type = ref('全部')
const priorities = { HIGH: '優先處理', MEDIUM: '建議處理', LOW: '有空再看' }
const plugins: Record<string, string> = { taiwanization: '台灣在地化', 'series-guide': '系列文導覽', 'data-freshness-alert': '資料時效提醒' }
const types = computed(() => ['全部', ...new Set(data.value?.items.map((i) => i.type))])
const items = computed(() => data.value?.items.filter((i) => type.value === '全部' || i.type === type.value) ?? [])
onMounted(async () => {
  try {
    data.value = await api.suggestions()
  } catch (e) {
    error.value = errorText(e)
  }
})
</script>

<template>
  <div class="ba-stack">
    <div v-if="error" class="ba-alert" role="alert">無法載入建議：{{ error }}</div>
    <VLoading v-else-if="!data" />
    <template v-else>
      <div class="ba-toolbar">
        <div class="ba-ranges" role="group" aria-label="建議類型">
          <button v-for="t in types" :key="t" type="button" :aria-pressed="type === t" @click="type = t">{{ t }}</button>
        </div>
      </div>
      <p v-if="!items.length" class="ba-info">目前沒有需要處理的項目。</p>
      <article v-for="i in items" :key="i.title" class="ba-panel ba-advice">
        <header>
          <h3>{{ i.title }}</h3>
          <span class="ba-tag" :class="i.priority.toLowerCase()">{{ priorities[i.priority] }}</span>
        </header>
        <p>{{ i.action }}</p>
        <p class="ba-muted">依據：{{ i.evidence }}</p>
        <ul v-if="i.posts.length" class="ba-list">
          <li v-for="p in i.posts" :key="p.name + p.title"><a :href="p.permalink" target="_blank" rel="noopener">{{ p.title }}</a><span class="ba-muted">{{ p.note }}</span></li>
        </ul>
      </article>
      <Panel v-if="data.pending.length" title="資料累積中" note="以下項目的資料還不夠，先不下結論">
        <ul class="ba-plain"><li v-for="p in data.pending" :key="p">{{ p }}</li></ul>
      </Panel>
      <p class="ba-note">
        建議由固定規則計算，使用近 30 天的統計與文章累計瀏覽，不會把資料送到外部服務。
        <template v-if="data.linkedPlugins.length">已結合外掛：{{ data.linkedPlugins.map((p) => plugins[p] ?? p).join('、') }}。</template>
      </p>
    </template>
  </div>
</template>
