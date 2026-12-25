<script setup lang="ts">
import { computed, ref } from 'vue'
import { number, percent } from '../format'
import type { Report } from '../api'

const props = defineProps<{ pyramid: Report['pyramid'] }>()
const selected = ref(0)
const tier = computed(() => props.pyramid.tiers[selected.value])
const steps = [4, 3, 1]
/** 三層等高，左右斜邊連成一個三角形。 */
const shape = (i: number) => {
  const a = (i / 3) * 50
  const b = ((i + 1) / 3) * 50
  return `polygon(${50 - a}% 0, ${50 + a}% 0, ${50 + b}% 100%, ${50 - b}% 100%)`
}
</script>

<template>
  <div>
    <div class="ba-pyramid" role="group" aria-label="內容金字塔，選擇一層查看文章">
      <button
        v-for="(t, i) in pyramid.tiers" :key="t.name" type="button" :aria-pressed="selected === i"
        :class="{ active: selected === i }" @click="selected = i"
      >
        <span class="ba-pyramid-shape"><span :style="{ clipPath: shape(i), background: `var(--ba-step-${steps[i]})` }" /></span>
        <span class="ba-pyramid-text">
          <span><b>{{ t.name }}</b> <span class="ba-muted">{{ t.description }}</span></span>
          <span>{{ number(t.posts) }} 篇，佔瀏覽 <b>{{ percent(t.share) }}</b></span>
        </span>
      </button>
    </div>
    <div v-if="tier" class="ba-tier">
      <h4>{{ tier.name }}文章 <span class="ba-muted">依{{ pyramid.metric }}排序</span></h4>
      <ul v-if="tier.items.length" class="ba-list ba-scroll">
        <li v-for="p in tier.items" :key="p.name">
          <a :href="p.permalink" target="_blank" rel="noopener">{{ p.title }}</a>
          <span class="ba-num">{{ number(p.views) }}</span>
        </li>
      </ul>
      <p v-else class="ba-muted">這一層還沒有文章。</p>
    </div>
    <p v-if="pyramid.tooNew" class="ba-note">另有 {{ pyramid.tooNew }} 篇發布未滿 14 天，還不列入比較。</p>
  </div>
</template>
