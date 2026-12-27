<script setup lang="ts">
withDefaults(defineProps<{ name: string | null; size?: number; strokeWidth?: number }>(), { size: 22, strokeWidth: 2 })
</script>

<template>
  <svg v-if="name === 'paw'" :width="size" :height="size" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <ellipse cx="7" cy="8" rx="2" ry="2.6" /><ellipse cx="12" cy="5.6" rx="2" ry="2.6" /><ellipse cx="17" cy="8" rx="2" ry="2.6" /><ellipse cx="12" cy="14.2" rx="4.4" ry="3.6" />
  </svg>
  <svg v-else :width="size" :height="size" viewBox="0 0 24 24" fill="none" stroke="currentColor" :stroke-width="strokeWidth" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <template v-if="name === 'bed'">
      <path d="M2 20v-6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v6" /><path d="M2 20h20" /><path d="M6 12V9a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v3" />
    </template>
    <template v-else-if="name === 'plate'"><circle cx="12" cy="12" r="8" /><circle cx="12" cy="12" r="3" /></template>
    <template v-else-if="name === 'book'">
      <path d="M12 6c-2-1.5-5-2-8-1v13c3-1 6-.5 8 1c2-1.5 5-2 8-1V5c-3-1-6-.5-8 1z" /><path d="M12 6v13" />
    </template>
    <path v-else-if="name === 'shirt'" d="M8 3 4 7l2 3 2-1v10h8V9l2 1 2-3-4-4-2 2h-4z" />
    <template v-else><rect x="4" y="4" width="16" height="16" rx="3" /><path d="m8 12 2.5 2.5L16 9" /></template>
  </svg>
</template>
