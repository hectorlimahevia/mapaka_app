<script setup lang="ts">
withDefaults(defineProps<{ size?: number }>(), { size: 18 })
</script>

<!-- Icona "moneda" triada per a la maqueta: els colors són fixos, no segueixen el rol. -->
<template>
  <svg :width="size" :height="size" viewBox="0 0 24 24" aria-hidden="true">
    <circle cx="12" cy="12" r="10.5" fill="#FFFDF7" stroke="#6C4DFF" stroke-width="1.4" />
    <circle cx="9.5" cy="13" r="4" fill="#6C4DFF" opacity=".9" />
    <circle cx="14.6" cy="10.3" r="2.3" fill="#FF5D8F" opacity=".9" />
    <circle cx="14.1" cy="15.6" r="1.8" fill="#FFC93C" />
  </svg>
</template>
