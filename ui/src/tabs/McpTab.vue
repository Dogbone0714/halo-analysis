<script setup lang="ts">
import { VButton, VLoading } from '@halo-dev/components'
import { computed, onMounted, ref } from 'vue'
import { api, type Tool } from '../api'
import { errorText } from '../format'
import Panel from './Panel.vue'

const available = ref(false)
const tools = ref<Tool[]>()
const error = ref('')
const selected = ref<Tool>()
const args = ref('{}')
const output = ref('')
const failed = ref('')
const running = ref(false)
const groups = computed(() => {
  const map = new Map<string, Tool[]>()
  tools.value?.forEach((t) => map.set(t.plugin, [...(map.get(t.plugin) ?? []), t]))
  return [...map]
})
const own = [
  ['get_overview', '流量總覽'], ['get_trends', '成長曲線'], ['get_reading_funnel', '閱讀漏斗'], ['get_content_pyramid', '內容金字塔'],
  ['list_post_performance', '文章表現'], ['get_writing_suggestions', '發展與寫作建議'], ['check_draft', '寫作檢查'], ['list_linked_tools', '可串接的外掛工具'],
]
onMounted(async () => {
  try {
    const result = await api.tools()
    available.value = result.available
    tools.value = result.items
  } catch (e) {
    error.value = errorText(e)
  }
})
function choose(t: Tool) {
  selected.value = t
  output.value = ''
  failed.value = ''
  const required = (t.inputSchema.required as string[] | undefined) ?? []
  args.value = JSON.stringify(Object.fromEntries(required.map((k) => [k, ''])), null, 2)
}
async function run() {
  let parsed: object
  output.value = ''
  failed.value = ''
  try {
    parsed = JSON.parse(args.value || '{}')
  } catch {
    failed.value = '參數不是正確的 JSON 格式'
    return
  }
  running.value = true
  try {
    output.value = JSON.stringify(await api.call(selected.value!.protocolName, parsed), null, 2)
  } catch (e) {
    failed.value = errorText(e)
  } finally {
    running.value = false
  }
}
</script>

<template>
  <div class="ba-stack">
    <div v-if="error" class="ba-alert" role="alert">無法載入工具：{{ error }}</div>
    <VLoading v-else-if="!tools" />
    <div v-else-if="!available" class="ba-info"><b>沒有偵測到官方 MCP Server。</b>請安裝並啟用 MCP Server 1.3.0 以上，再重新啟用「部落格分析」。其他分析功能不受影響。</div>
    <template v-else>
      <Panel title="AI 可以呼叫的分析工具" note="到「工具 → MCP 服務」編輯存取金鑰，勾選工具後，Claude 等 AI 就能使用。全部唯讀，不含訪客 IP。">
        <ul class="ba-toolgrid"><li v-for="[name, label] in own" :key="name"><b>{{ label }}</b><code>blog-analysis__{{ name }}</code></li></ul>
      </Panel>
      <div class="ba-grid2">
        <Panel title="其他外掛的工具" note="這個外掛只會呼叫標示唯讀的工具">
          <p v-if="!groups.length" class="ba-muted">目前沒有其他外掛提供 MCP 工具。</p>
          <div v-for="[plugin, list] in groups" :key="plugin" class="ba-toolgroup">
            <h4>{{ plugin }}</h4>
            <button v-for="t in list" :key="t.protocolName" type="button" :disabled="!t.readOnly" :aria-pressed="selected === t" @click="choose(t)">
              <b>{{ t.title }}</b><span class="ba-muted">{{ t.readOnly ? t.description : '會修改資料，只能由 AI 透過存取金鑰呼叫' }}</span>
            </button>
          </div>
        </Panel>
        <Panel title="試用工具" :note="selected ? selected.protocolName : '從左側選一個工具'">
          <form v-if="selected" class="ba-form" @submit.prevent="run">
            <label>參數（JSON）<textarea v-model="args" class="ba-input ba-code" rows="6" /></label>
            <details><summary>參數說明</summary><pre class="ba-code">{{ JSON.stringify(selected.inputSchema, null, 2) }}</pre></details>
            <VButton type="secondary" :loading="running" @click="run">執行</VButton>
          </form>
          <div v-if="failed" class="ba-alert" role="alert">{{ failed }}</div>
          <pre v-if="output" class="ba-code ba-output">{{ output }}</pre>
        </Panel>
      </div>
    </template>
  </div>
</template>
