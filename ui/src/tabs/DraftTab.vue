<script setup lang="ts">
import { VButton } from '@halo-dev/components'
import { onMounted, ref } from 'vue'
import { api, type DraftResult, type PostStat } from '../api'
import { errorText } from '../format'
import Panel from './Panel.vue'

const posts = ref<PostStat[]>([])
const postName = ref('')
const title = ref('')
const excerpt = ref('')
const content = ref('')
const result = ref<DraftResult>()
const error = ref('')
const loading = ref(false)

async function check() {
  loading.value = true
  error.value = ''
  try {
    result.value = await api.check(
      postName.value ? { postName: postName.value } : { title: title.value, excerpt: excerpt.value, content: content.value },
    )
  } catch (e) {
    result.value = undefined
    error.value = errorText(e)
  } finally {
    loading.value = false
  }
}
onMounted(async () => {
  try {
    posts.value = (await api.report(30)).posts
  } catch {
    // 選單載入失敗時仍可貼上草稿檢查
  }
})
</script>

<template>
  <div class="ba-grid2">
    <Panel title="檢查文章" note="檢查內容不會儲存">
      <form class="ba-form" @submit.prevent="check">
        <label>要檢查的內容
          <select v-model="postName" class="ba-input" @change="result = undefined">
            <option value="">貼上草稿</option>
            <option v-for="p in posts" :key="p.name" :value="p.name">{{ p.title }}</option>
          </select>
        </label>
        <template v-if="!postName">
          <label>標題<input v-model="title" class="ba-input" /></label>
          <label>摘要<textarea v-model="excerpt" class="ba-input" rows="3" /></label>
          <label>內文（Markdown 或 HTML）<textarea v-model="content" class="ba-input" rows="12" /></label>
        </template>
        <VButton type="secondary" native-type="submit" :loading="loading" :disabled="!postName && !title.trim() && !content.trim()" @click="check">開始檢查</VButton>
      </form>
    </Panel>
    <Panel title="檢查結果">
      <div v-if="error" class="ba-alert" role="alert">無法檢查：{{ error }}</div>
      <p v-else-if="!result" class="ba-muted">選一篇文章或貼上草稿，會檢查標題、摘要、結構、圖片、連結與用語。</p>
      <div v-else aria-live="polite">
        <div class="ba-score"><strong>{{ result.score }}</strong><span class="ba-muted">分，約 {{ result.words.toLocaleString('zh-TW') }} 字，閱讀約 {{ result.minutes }} 分鐘</span></div>
        <ul class="ba-checks">
          <li v-for="c in result.checks" :key="c.item" :class="c.status.toLowerCase()">
            <span class="ba-mark" aria-hidden="true">{{ c.status === 'GOOD' ? '✓' : '!' }}</span>
            <div><b>{{ c.item }}</b><span class="ba-sr">{{ c.status === 'GOOD' ? '通過' : '可以改善' }}</span><p>{{ c.message }}</p></div>
          </li>
        </ul>
      </div>
    </Panel>
  </div>
</template>
