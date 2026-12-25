<script setup lang="ts">
defineProps<{ title: string; note?: string }>()
</script>

<template>
  <section class="ba-panel">
    <header>
      <div>
        <h3>{{ title }}</h3>
        <p v-if="note" class="ba-muted">{{ note }}</p>
      </div>
      <slot name="actions" />
    </header>
    <slot />
  </section>
</template>
