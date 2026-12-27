<script setup lang="ts">
import type { RedemptionItemType } from '@/types/child'

withDefaults(defineProps<{ type: RedemptionItemType; size?: number }>(), { size: 44 })

const COLORS: Record<RedemptionItemType, string> = { SCREEN_TIME: '#FF5D8F', MONEY: '#F5A623', ACTIVITY: '#2ECC71' }
</script>

<template>
  <span class="redemption-icon" :style="{ width: `${size}px`, height: `${size}px`, background: COLORS[type] }">
    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
      <template v-if="type === 'SCREEN_TIME'"><rect x="7" y="2" width="10" height="20" rx="2" /><line x1="11" y1="18" x2="13" y2="18" /></template>
      <template v-else-if="type === 'MONEY'">
        <circle cx="12" cy="12" r="9" /><text x="12" y="16" text-anchor="middle" font-size="10" font-weight="800" fill="#fff" stroke="none">€</text>
      </template>
      <template v-else>
        <path d="M3 8a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v2a2 2 0 0 0 0 4v2a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-2a2 2 0 0 0 0-4z" />
        <line x1="9" y1="7" x2="9" y2="9" /><line x1="9" y1="15" x2="9" y2="17" /><line x1="9" y1="11" x2="9" y2="13" />
      </template>
    </svg>
  </span>
</template>

<style scoped>
.redemption-icon {
  flex: 0 0 auto;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>
