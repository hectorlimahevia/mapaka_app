<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import api from '@/services/api'
import { useAuthStore } from '@/stores/auth'
import BaseButton from '@/components/base/BaseButton.vue'
import PointsStepper from '@/components/base/PointsStepper.vue'
import RedemptionIcon from '@/components/base/RedemptionIcon.vue'
import { apiErrorMessage } from '@/utils/apiError'
import type { PendingActivity, RedemptionCatalogItem, RedemptionCatalogRequest, RedemptionItemType } from '@/types/parent'

const { t } = useI18n()
const auth = useAuthStore()

const items = ref<RedemptionCatalogItem[]>([])
const pending = ref<PendingActivity[]>([])
const loading = ref(true)
const busyId = ref<string | null>(null)
const error = ref<string | null>(null)

const TYPES: RedemptionItemType[] = ['MONEY', 'SCREEN_TIME', 'ACTIVITY']
const formOpen = ref(false)
const saving = ref(false)
const formError = ref<string | null>(null)
const form = reactive({
  name: '',
  itemType: 'ACTIVITY' as RedemptionItemType,
  pointsCost: 50,
  moneyAmount: null as number | null,
  screenMinutes: null as number | null,
})

async function load() {
  const familyId = auth.familyId
  if (!familyId) return
  try {
    const [catalogRes, pendingRes] = await Promise.all([
      api.get<RedemptionCatalogItem[]>(`/api/families/${familyId}/redemption-catalog`),
      api.get<PendingActivity[]>(`/api/families/${familyId}/redemption-items/pending`),
    ])
    items.value = catalogRes.data
    pending.value = pendingRes.data
  } catch (err) {
    error.value = apiErrorMessage(err)
  } finally {
    loading.value = false
  }
}

function openForm() {
  Object.assign(form, { name: '', itemType: 'ACTIVITY', pointsCost: 50, moneyAmount: null, screenMinutes: null })
  formError.value = null
  formOpen.value = true
}

async function addItem() {
  formError.value = null
  if (!form.name.trim()) {
    formError.value = t('catalog.missingName')
    return
  }
  // Un input numèric buit arriba com a '' (no null): Number() ho deixa en 0 i cau aquí.
  const value = form.itemType === 'MONEY' ? form.moneyAmount : form.itemType === 'SCREEN_TIME' ? form.screenMinutes : 1
  if (!(Number(value) > 0)) {
    formError.value = t('errors.INVALID_REDEMPTION_ITEM')
    return
  }
  saving.value = true
  const payload: RedemptionCatalogRequest = {
    name: form.name.trim(),
    icon: null,
    itemType: form.itemType,
    pointsCost: form.pointsCost,
    moneyAmount: form.itemType === 'MONEY' ? form.moneyAmount : null,
    screenMinutes: form.itemType === 'SCREEN_TIME' ? form.screenMinutes : null,
  }
  try {
    const { data } = await api.post<RedemptionCatalogItem>(`/api/families/${auth.familyId}/redemption-catalog`, payload)
    items.value.push(data)
    formOpen.value = false
  } catch (err) {
    formError.value = apiErrorMessage(err)
  } finally {
    saving.value = false
  }
}

async function runOn(id: string, request: () => Promise<unknown>, onDone: () => void) {
  if (busyId.value) return
  busyId.value = id
  error.value = null
  try {
    await request()
    onDone()
  } catch (err) {
    error.value = apiErrorMessage(err)
  } finally {
    busyId.value = null
  }
}

function remove(item: RedemptionCatalogItem) {
  return runOn(item.id, () => api.delete(`/api/redemption-catalog/${item.id}`), () => {
    items.value = items.value.filter((i) => i.id !== item.id)
  })
}

function markDone(activity: PendingActivity) {
  return runOn(activity.id, () => api.patch(`/api/redemption-items/${activity.id}/complete`), () => {
    pending.value = pending.value.filter((p) => p.id !== activity.id)
  })
}

onMounted(load)
</script>

<template>
  <div class="canjes">
    <header class="canjes__head">
      <h1>{{ t('catalog.title') }}</h1>
      <p>{{ t('catalog.subtitle') }}</p>
    </header>

    <div class="canjes__body">
      <p v-if="error" class="canjes__error" role="alert">{{ error }}</p>

      <details v-if="!loading" class="pending" :open="pending.length > 0">
        <summary>{{ t('catalog.pendingTitle', { n: pending.length }) }}</summary>
        <p v-if="pending.length === 0" class="canjes__empty">{{ t('catalog.pendingEmpty') }}</p>
        <div v-for="activity in pending" :key="activity.id" class="pending__row">
          <div class="item__info">
            <div class="item__name">{{ activity.name }}</div>
            <div class="item__sub">{{ activity.childDisplayName }}</div>
          </div>
          <BaseButton variant="primary" class="pending__done" :disabled="!!busyId" @click="markDone(activity)">{{ t('catalog.pendingDone') }}</BaseButton>
        </div>
      </details>

      <p v-if="!loading && items.length === 0 && !formOpen" class="canjes__empty">{{ t('catalog.empty') }}</p>

      <div v-for="item in items" :key="item.id" class="item">
        <RedemptionIcon :type="item.itemType" :size="40" />
        <div class="item__info">
          <div class="item__name">{{ item.name }}</div>
          <div class="item__sub">{{ t(`catalog.type${item.itemType}`) }} · {{ t('common.pointsValue', { n: item.pointsCost }) }}</div>
        </div>
        <button type="button" class="item__remove" :disabled="!!busyId" :aria-label="t('catalog.remove', { name: item.name })" @click="remove(item)">✕</button>
      </div>

      <form v-if="formOpen" class="canje-form" @submit.prevent="addItem">
        <div>
          <label class="canje-form__label" for="rName">{{ t('catalog.nameLabel') }}</label>
          <input id="rName" v-model="form.name" type="text" maxlength="150" :placeholder="t('catalog.namePlaceholder')" />
        </div>
        <div>
          <span id="typeLbl" class="canje-form__label">{{ t('catalog.typeLabel') }}</span>
          <div class="canje-form__types" role="group" aria-labelledby="typeLbl">
            <button
              v-for="type in TYPES"
              :key="type"
              type="button"
              :class="{ active: form.itemType === type }"
              :aria-pressed="form.itemType === type"
              @click="form.itemType = type"
            >
              {{ t(`catalog.type${type}`) }}
            </button>
          </div>
        </div>
        <div v-if="form.itemType === 'MONEY'">
          <label class="canje-form__label" for="rMoney">{{ t('catalog.moneyLabel') }}</label>
          <input id="rMoney" v-model.number="form.moneyAmount" type="number" min="0" step="0.01" inputmode="decimal" placeholder="5" />
        </div>
        <div v-if="form.itemType === 'SCREEN_TIME'">
          <label class="canje-form__label" for="rScreen">{{ t('catalog.screenLabel') }}</label>
          <input id="rScreen" v-model.number="form.screenMinutes" type="number" min="0" step="1" inputmode="numeric" placeholder="10" />
        </div>
        <div class="canje-form__cost">
          <span class="canje-form__label">{{ t('catalog.costLabel') }}</span>
          <PointsStepper v-model="form.pointsCost" :step="10" :label="t('catalog.costLabel')" />
        </div>
        <p v-if="formError" class="canjes__error" role="alert">{{ formError }}</p>
        <div class="canje-form__actions">
          <BaseButton type="button" variant="ghost" :disabled="saving" @click="formOpen = false">{{ t('common.cancel') }}</BaseButton>
          <BaseButton type="submit" variant="primary" :disabled="saving">{{ saving ? t('common.saving') : t('catalog.addShort') }}</BaseButton>
        </div>
      </form>

      <button v-else type="button" class="canjes__add" @click="openForm">
        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" aria-hidden="true"><path d="M12 5v14M5 12h14" /></svg>
        {{ t('catalog.add') }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.canjes__head {
  background: var(--primary);
  color: white;
  padding: 18px 20px 20px;
}

.canjes__head > * {
  max-width: 640px;
  margin-inline: auto;
}

.canjes__head h1 {
  font-size: 19px;
}

.canjes__head p {
  font-size: 13px;
  opacity: 0.9;
  margin-block: 6px 0;
}

.canjes__body {
  max-width: 676px;
  margin: 0 auto;
  padding: 16px 18px 2rem;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.canjes__empty {
  color: var(--muted);
  font-size: 0.85rem;
  margin: 0;
}

.canjes__error {
  color: var(--error);
  font-size: 0.85rem;
  font-weight: 700;
  margin: 0;
}

.item,
.pending,
.canje-form {
  background: white;
  border-radius: 16px;
}

.item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
}

.item__info {
  flex: 1;
  min-width: 0;
}

.item__name {
  font-weight: 700;
  font-size: 14px;
  overflow-wrap: anywhere;
}

.item__sub {
  font-size: 12px;
  color: var(--muted);
}

.item__remove {
  width: 32px;
  height: 32px;
  flex: 0 0 auto;
  border-radius: 50%;
  border: none;
  background: #fbeaea;
  color: var(--error);
  font-weight: 800;
  cursor: pointer;
}

.item__remove:disabled {
  opacity: 0.5;
}

.pending {
  padding: 12px 14px;
}

.pending summary {
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
}

.pending__row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-top: 10px;
  margin-top: 10px;
  border-top: 1px solid #f0eef8;
}

.pending .canjes__empty {
  margin-top: 8px;
}

.pending__done {
  padding: 0.45rem 0.9rem;
  font-size: 0.82rem;
}

.canjes__add {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 14px;
  border-radius: 16px;
  border: 2px dashed #c9c3e8;
  background: transparent;
  color: var(--primary);
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
}

.canje-form {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.canje-form__label {
  display: block;
  font-size: 12px;
  font-weight: 700;
  margin-bottom: 5px;
}

.canje-form input {
  font: inherit;
  font-size: 16px;
  width: 100%;
  padding: 10px 12px;
  border: 1.5px solid #e1def0;
  border-radius: 12px;
}

.canje-form__types {
  display: flex;
  gap: 6px;
}

.canje-form__types button {
  flex: 1;
  padding: 8px 4px;
  border-radius: 10px;
  border: none;
  background: #f2f0fa;
  color: var(--text);
  font-size: 12px;
  font-weight: 700;
  cursor: pointer;
}

.canje-form__types button.active {
  background: var(--primary);
  color: white;
}

.canje-form__cost {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.canje-form__cost .canje-form__label {
  margin: 0;
}

.canje-form__actions {
  display: flex;
  gap: 10px;
}

.canje-form__actions > * {
  flex: 1;
}

.canjes__add:focus-visible,
.item__remove:focus-visible,
.pending summary:focus-visible,
.canje-form__types button:focus-visible,
.canje-form input:focus-visible {
  outline: 3px solid var(--accent);
  outline-offset: 2px;
}
</style>
