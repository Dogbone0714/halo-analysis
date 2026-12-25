<script setup lang="ts">
import { computed } from 'vue'
import type { Report } from '../api'
import BarList from '../charts/BarList.vue'
import HeatMap from '../charts/HeatMap.vue'
import { country } from '../format'
import Panel from './Panel.vue'

const props = defineProps<{ report: Report }>()
const loyalty = computed(() => {
  const { newVisitors, returningVisitors } = props.report.overview
  return newVisitors + returningVisitors
    ? [{ name: '新訪客', count: newVisitors }, { name: '回訪', count: returningVisitors }]
    : []
})
const countries = computed(() => props.report.countries.map((c) => ({ ...c, name: country(c.name) })))
</script>

<template>
  <div class="ba-stack">
    <div class="ba-grid2">
      <Panel title="讀者從哪裡來" note="以每次造訪的第一個來源計算"><BarList :items="report.sources" :limit="10" /></Panel>
      <div class="ba-stack">
        <Panel title="新訪客與回訪" note="以 Cookie 識別，換裝置或清除 Cookie 會算成新訪客"><BarList :items="loyalty" /></Panel>
        <Panel title="裝置"><BarList :items="report.devices" /></Panel>
      </div>
    </div>
    <Panel title="熱門時段" note="台灣時間，各星期與小時的瀏覽次數"><HeatMap :hours="report.hours" /></Panel>
    <div class="ba-grid3">
      <Panel title="瀏覽器"><BarList :items="report.browsers" :limit="6" /></Panel>
      <Panel title="作業系統"><BarList :items="report.systems" :limit="6" /></Panel>
      <Panel title="國家或地區" note="由 Cloudflare 提供，未使用時不會顯示"><BarList :items="countries" :limit="6" /></Panel>
    </div>
  </div>
</template>
