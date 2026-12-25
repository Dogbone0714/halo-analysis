<script setup lang="ts">
import { Dialog, Toast, VButton, VLoading } from '@halo-dev/components'
import { computed, onMounted, ref } from 'vue'
import { api, type Exclusions, type Visitor } from '../api'
import { country, dateTime, errorText } from '../format'
import Panel from './Panel.vue'

const visitors = ref<Visitor[]>()
const total = ref(0)
const page = ref(1)
const size = ref(20)
const keyword = ref('')
const exclusions = ref<Exclusions>()
const newIp = ref('')
const error = ref('')
const pages = computed(() => Math.max(1, Math.ceil(total.value / size.value)))
const mineExcluded = computed(() => !!exclusions.value?.currentIp && exclusions.value.ips.includes(exclusions.value.currentIp))

async function load() {
  try {
    const result = await api.visitors(page.value, keyword.value)
    visitors.value = result.items
    total.value = result.total
    size.value = result.size
    exclusions.value = await api.exclusions()
    error.value = ''
  } catch (e) {
    error.value = errorText(e)
  }
}
async function update(body: { visitor?: string; ip?: string; excluded: boolean }) {
  try {
    await api.exclude(body)
    Toast.success(body.excluded ? '已排除，過去的紀錄也不再計入' : '已恢復計入')
    newIp.value = ''
    await load()
  } catch (e) {
    Toast.error(errorText(e))
  }
}
function confirmIp(ip: string) {
  Dialog.warning({
    title: `排除 ${ip}？`,
    description: '同一個網路的所有訪客都不會計入，過去的紀錄也一樣。之後可以在排除名單恢復。',
    confirmText: '排除',
    cancelText: '取消',
    onConfirm: () => update({ ip, excluded: true }),
  })
}
function go(to: number) {
  page.value = to
  load()
}
onMounted(load)

const notice = `本站使用第一方 Cookie（blog_analysis_vid，保存期限最長 400 天）與 IP 位址統計瀏覽情形，記錄的項目包含瀏覽頁面、來源網站、裝置類型、停留時間與閱讀進度，僅用於了解與改善網站內容，不會提供給第三方，也不會跨網站追蹤。IP 位址在保留期限屆滿後自動清除。若不希望被統計，請在本站任一網址後加上 ?analysis=off，或在瀏覽器封鎖 Cookie 與指令碼。如需查詢或刪除您的資料，請與站長聯絡。`
async function copy() {
  try {
    await navigator.clipboard.writeText(notice)
    Toast.success('已複製')
  } catch {
    Toast.error('無法複製，請手動選取文字')
  }
}
</script>

<template>
  <div class="ba-stack">
    <div v-if="error" class="ba-alert" role="alert">無法載入：{{ error }}</div>
    <Panel title="訪客紀錄" :note="`共 ${total.toLocaleString('zh-TW')} 位訪客，已排除爬蟲、管理員與排除名單`">
      <template #actions>
        <form class="ba-inline" @submit.prevent="go(1)"><input v-model="keyword" class="ba-input" type="search" placeholder="搜尋 IP" aria-label="搜尋 IP" /><VButton @click="go(1)">搜尋</VButton></form>
      </template>
      <VLoading v-if="!visitors && !error" />
      <p v-else-if="!visitors?.length" class="ba-muted">還沒有訪客紀錄。</p>
      <div v-else class="ba-table">
        <table>
          <thead><tr><th>IP</th><th>裝置</th><th>來源</th><th class="ba-num">造訪</th><th class="ba-num">瀏覽</th><th>最近瀏覽</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="v in visitors" :key="v.visitor">
              <td>{{ v.ip ?? '已清除' }}<small v-if="v.country" class="ba-muted">{{ country(v.country) }}</small></td>
              <td>{{ v.device }}<small class="ba-muted">{{ v.os }}，{{ v.browser }}</small></td>
              <td>{{ v.source }}</td>
              <td class="ba-num">{{ v.sessions }}</td>
              <td class="ba-num">{{ v.views }}</td>
              <td class="ba-title">{{ dateTime(v.lastSeen) }}<small class="ba-muted">{{ v.lastPath }}</small></td>
              <td class="ba-actions">
                <button type="button" class="ba-link" @click="update({ visitor: v.visitor, excluded: true })">排除訪客</button>
                <button v-if="v.ip" type="button" class="ba-link" @click="confirmIp(v.ip)">排除 IP</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-if="pages > 1" class="ba-pager">
        <VButton size="sm" :disabled="page <= 1" @click="go(page - 1)">上一頁</VButton><span>{{ page }} / {{ pages }}</span><VButton size="sm" :disabled="page >= pages" @click="go(page + 1)">下一頁</VButton>
      </div>
    </Panel>

    <div class="ba-grid2">
      <Panel title="排除名單" note="你登入後台時的瀏覽會自動排除，並記住那個瀏覽器">
        <p v-if="exclusions?.currentIp">你目前的 IP 是 <b>{{ exclusions.currentIp }}</b>
          <button v-if="!mineExcluded" type="button" class="ba-link" @click="confirmIp(exclusions.currentIp)">排除這個 IP</button><span v-else class="ba-muted">（已排除）</span>
        </p>
        <form class="ba-inline" @submit.prevent="update({ ip: newIp, excluded: true })">
          <input v-model="newIp" class="ba-input" placeholder="IP 或網段，例如 203.0.113.0/24" aria-label="IP 或網段" /><VButton :disabled="!newIp.trim()" @click="update({ ip: newIp, excluded: true })">加入</VButton>
        </form>
        <ul v-if="exclusions && exclusions.ips.length + exclusions.visitors.length" class="ba-list ba-scroll">
          <li v-for="ip in exclusions.ips" :key="ip"><span>{{ ip }}</span><button type="button" class="ba-link" @click="update({ ip, excluded: false })">恢復計入</button></li>
          <li v-for="v in exclusions.visitors" :key="v"><span>訪客 {{ v.slice(0, 8) }}</span><button type="button" class="ba-link" @click="update({ visitor: v, excluded: false })">恢復計入</button></li>
        </ul>
        <p class="ba-note">想排除其他裝置，用那台裝置開啟部落格首頁並在網址後加上 <code>?analysis=off</code>；改成 <code>?analysis=on</code> 可恢復。</p>
      </Panel>
      <Panel title="隱私權聲明範本" note="IP 屬於個人資料，請在隱私權政策告知讀者。範本僅供參考，不是法律意見。">
        <template #actions><VButton size="sm" @click="copy">複製</VButton></template>
        <p class="ba-notice">{{ notice }}</p>
      </Panel>
    </div>
  </div>
</template>
