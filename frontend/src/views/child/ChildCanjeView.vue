<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import api from '@/services/api'
import { useAuthStore } from '@/stores/auth'
import RedemptionIcon from '@/components/base/RedemptionIcon.vue'
import { apiErrorMessage } from '@/utils/apiError'
import type { PointsStatusResponse, RedemptionCatalogItem, RedemptionResponse } from '@/types/child'

const { t } = useI18n()
const auth = useAuthStore()

const points = ref(0)
const catalog = ref<RedemptionCatalogItem[]>([])
const selected = ref<Set<string>>(new Set())
const loading = ref(true)
const submitting = ref(false)
const error = ref<string | null>(null)
const result = ref<RedemptionResponse | null>(null)

const total = computed(() => catalog.value.filter((i) => selected.value.has(i.id)).reduce((sum, i) => sum + i.pointsCost, 0))
const remaining = computed(() => points.value - total.value)
const confirmDisabled = computed(() => total.value === 0 || total.value > points.value || submitting.value)

async function load() {
  const childId = auth.childId
  if (!childId) return
  try {
    const [pointsRes, catalogRes] = await Promise.all([
      api.get<PointsStatusResponse>(`/api/children/${childId}/points`),
      api.get<RedemptionCatalogItem[]>(`/api/children/${childId}/redemptions/catalog`),
    ])
    points.value = pointsRes.data.balance
    catalog.value = catalogRes.data
    // Un premi que un pare acaba de treure no pot quedar triat sense que es vegi.
    selected.value = new Set([...selected.value].filter((id) => catalog.value.some((i) => i.id === id)))
  } catch (err) {
    error.value = apiErrorMessage(err)
  } finally {
    loading.value = false
  }
}

function toggle(id: string) {
  const next = new Set(selected.value)
  if (!next.delete(id)) next.add(id)
  selected.value = next
}

async function confirm() {
  if (confirmDisabled.value) return
  submitting.value = true
  error.value = null
  try {
    const { data } = await api.post<RedemptionResponse>(`/api/children/${auth.childId}/redemptions`, {
      catalogItemIds: [...selected.value],
    })
    result.value = data
  } catch (err) {
    await load()
    error.value = apiErrorMessage(err)
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-if="result" class="canje-done" role="status">
    <div class="canje-done__check">
      <svg width="42" height="42" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 6 9 17l-5-5" /></svg>
    </div>
    <h2>{{ t('canje.doneTitle') }}</h2>
    <div class="canje-done__items">
      <div v-for="item in result.items" :key="item.id">{{ item.name }}</div>
    </div>
    <div class="canje-done__balance">{{ t('canje.newBalance', { n: result.balance }) }}</div>
    <RouterLink :to="{ name: 'child-tasques' }" class="canje-done__back">{{ t('canje.backToTasks') }}</RouterLink>
  </div>

  <div v-else class="canje">
    <header class="canje__head">
      <RouterLink :to="{ name: 'child-tasques' }" class="canje__back">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 18l-6-6 6-6" /></svg>
        {{ t('canje.back') }}
      </RouterLink>
      <h1>{{ t('canje.title') }}</h1>
      <div v-if="!loading" class="canje__balance">{{ t('canje.balance', { n: points }) }}</div>
    </header>

    <div class="canje__list">
      <p v-if="!loading && catalog.length === 0 && !error" class="canje__empty">{{ t('canje.empty') }}</p>
      <button
        v-for="item in catalog"
        :key="item.id"
        type="button"
        class="reward-row"
        :class="{ 'reward-row--selected': selected.has(item.id) }"
        :aria-pressed="selected.has(item.id)"
        @click="toggle(item.id)"
      >
        <RedemptionIcon :type="item.itemType" />
        <span class="reward-row__info">
          <span class="reward-row__name">{{ item.name }}</span>
          <span class="reward-row__type">{{ t(`canje.type${item.itemType}`) }}</span>
        </span>
        <span class="reward-row__cost">{{ t('common.pointsValue', { n: item.pointsCost }) }}</span>
        <span class="reward-row__check" aria-hidden="true">
          <svg v-if="selected.has(item.id)" width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6 9 17l-5-5" /></svg>
        </span>
      </button>
    </div>

    <p v-if="error" class="canje__error" role="alert">{{ error }}</p>

    <footer v-if="catalog.length > 0" class="canje__footer">
      <div class="canje__totals" aria-live="polite">
        <span>{{ t('canje.selected', { n: total }) }}</span>
        <span :class="{ 'canje__over': remaining < 0 }">{{ t('canje.remaining', { n: remaining }) }}</span>
      </div>
      <button type="button" class="canje__confirm" :disabled="confirmDisabled" @click="confirm">
        {{ submitting ? t('common.saving') : t('canje.confirm') }}
      </button>
    </footer>
  </div>
</template>

<style scoped>
.canje {
  max-width: 480px;
  min-height: 100%;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
}

.canje__head {
  background: var(--primary);
  color: white;
  padding: 18px 20px 24px;
  border-radius: 0 0 28px 28px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.canje__head h1 {
  font-size: 20px;
}

.canje__back {
  display: flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  color: white;
  text-decoration: none;
  font-size: 13px;
  font-weight: 700;
  opacity: 0.9;
}

.canje__balance {
  font-size: 14px;
  font-weight: 700;
  opacity: 0.9;
}

.canje__list {
  flex: 1;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.canje__empty {
  color: var(--muted);
  font-size: 0.9rem;
  text-align: center;
  margin: 1.5rem 0;
}

.canje__error {
  color: var(--error);
  font-size: 0.85rem;
  font-weight: 700;
  margin: 0;
  padding: 0 18px 12px;
}

.reward-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-radius: 18px;
  border: 2px solid #f0eefb;
  background: white;
  color: var(--text);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease;
}

.reward-row--selected {
  border-color: var(--primary);
}

.reward-row__info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.reward-row__name {
  font-family: var(--font-heading);
  font-weight: 700;
  font-size: 15px;
  line-height: 1.25;
  overflow-wrap: anywhere;
}

.reward-row__type {
  font-size: 12px;
  color: var(--muted);
}

.reward-row__cost {
  background: #fff4d6;
  color: #8a6b00;
  font-weight: 800;
  font-size: 12px;
  padding: 4px 10px;
  border-radius: 999px;
  white-space: nowrap;
}

.reward-row__check {
  width: 22px;
  height: 22px;
  flex: 0 0 auto;
  border-radius: 50%;
  border: 2px solid #e3e0f5;
  display: flex;
  align-items: center;
  justify-content: center;
}

.reward-row--selected .reward-row__check {
  border-color: var(--primary);
  background: var(--primary);
}

/* `sticky` ja descompta el padding del contenidor que fa scroll, que és l'espai reservat
   per a la barra inferior: amb 0 n'hi ha prou per quedar-hi just a sobre. */
.canje__footer {
  position: sticky;
  bottom: 0;
  background: var(--bg);
  border-top: 1px solid #efecf9;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.canje__totals {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  font-size: 13px;
  color: var(--muted);
}

.canje__over {
  color: var(--error);
  font-weight: 700;
}

.canje__confirm,
.canje-done__back {
  background: var(--primary);
  color: white;
  border: none;
  font-family: var(--font-heading);
  font-size: 16px;
  font-weight: 700;
  text-decoration: none;
  cursor: pointer;
}

.canje__confirm {
  border-radius: 16px;
  padding: 14px;
}

.canje__confirm:disabled {
  background: #c9c3e8;
  cursor: default;
}

.canje-done {
  min-height: 100%;
  max-width: 480px;
  margin: 0 auto;
  padding: 32px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
  text-align: center;
  animation: pop-in 480ms cubic-bezier(0.34, 1.56, 0.64, 1) both;
}

.canje-done__check {
  width: 84px;
  height: 84px;
  border-radius: 50%;
  background: var(--success);
  display: flex;
  align-items: center;
  justify-content: center;
}

.canje-done h2 {
  font-size: 22px;
}

.canje-done__items {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.canje-done__items > div {
  background: white;
  border-radius: 14px;
  padding: 12px 16px;
  font-weight: 700;
  text-align: left;
}

.canje-done__balance {
  font-size: 14px;
  color: var(--muted);
}

.canje-done__back {
  padding: 13px 24px;
  border-radius: 999px;
}

.canje__back:focus-visible,
.reward-row:focus-visible,
.canje__confirm:focus-visible,
.canje-done__back:focus-visible {
  outline: 3px solid var(--accent);
  outline-offset: 2px;
}

@keyframes pop-in {
  from {
    transform: scale(0.6);
    opacity: 0;
  }
  to {
    transform: scale(1);
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .canje-done {
    animation: none;
  }
}
</style>
