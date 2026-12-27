<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import api from '@/services/api'
import { useAuthStore } from '@/stores/auth'
import { useChildTasksStore } from '@/stores/childTasks'
import BaseButton from '@/components/base/BaseButton.vue'
import ChildAvatar from '@/components/base/ChildAvatar.vue'
import PointsIcon from '@/components/base/PointsIcon.vue'
import TaskIcon from '@/components/base/TaskIcon.vue'
import { apiErrorMessage } from '@/utils/apiError'
import { taskIconColor } from '@/utils/taskIcons'
import type { ChildTaskResponse, PointsStatusResponse } from '@/types/child'

const { t } = useI18n()
const auth = useAuthStore()
const childTasks = useChildTasksStore()
const tasks = ref<ChildTaskResponse[]>([])
const points = ref<number | null>(null)
const loading = ref(true)
const completingId = ref<string | null>(null)
const error = ref<string | null>(null)

const CONFETTI = [
  { dx: -34, dy: -26, color: '#6C4DFF', delay: '0ms' },
  { dx: -10, dy: -42, color: '#FF5D8F', delay: '40ms' },
  { dx: 18, dy: -38, color: '#FFC93C', delay: '20ms' },
  { dx: 34, dy: -14, color: '#2ECC71', delay: '60ms' },
  { dx: 24, dy: 18, color: '#6C4DFF', delay: '30ms' },
  { dx: -22, dy: 20, color: '#FF5D8F', delay: '50ms' },
]
const justCompletedId = ref<string | null>(null)
let celebrationHandle: ReturnType<typeof setTimeout> | undefined

function celebrate(taskId: string) {
  clearTimeout(celebrationHandle)
  justCompletedId.value = taskId
  celebrationHandle = setTimeout(() => (justCompletedId.value = null), 750)
}
onUnmounted(() => clearTimeout(celebrationHandle))

const statusLabel = computed<Record<ChildTaskResponse['status'], string>>(() => ({
  AVAILABLE: '',
  PENDING: t('tasques.statusPending'),
  APPROVED: t('tasques.statusApproved'),
  REJECTED: t('tasques.statusRejected'),
  CLAIMED_BY_OTHERS: t('tasques.statusClaimedByOthers'),
}))

function isDone(task: ChildTaskResponse) {
  return task.status === 'PENDING' || task.status === 'APPROVED'
}

function detail(task: ChildTaskResponse) {
  if (task.status === 'CLAIMED_BY_OTHERS' && task.participantNames.length) {
    return t('tasques.claimedByNames', { names: task.participantNames.join(', ') })
  }
  if (task.status === 'PENDING' && task.participantNames.length > 1) {
    return t('tasques.collaboratedWith', { names: task.participantNames.filter((n) => n !== auth.displayName).join(', ') })
  }
  return statusLabel.value[task.status]
}

async function load() {
  const childId = auth.childId
  if (!childId) return
  const [tasksRes, pointsRes] = await Promise.all([
    api.get<ChildTaskResponse[]>(`/api/children/${childId}/tasks`),
    api.get<PointsStatusResponse>(`/api/children/${childId}/points`),
  ])
  tasks.value = tasksRes.data
  points.value = pointsRes.data.balance
  loading.value = false
}

// Assistent de col·laboració — només per a tasques amb més d'un fill assignat, i només amb ells.
const collabTask = ref<ChildTaskResponse | null>(null)
const collabStep = ref<1 | 2>(1)
const collabSelected = ref<string[]>([])
const submittingCollab = ref(false)
const collabDone = ref(false)

const collabParticipantCount = computed(() => 1 + collabSelected.value.length)
const collabSharePoints = computed(() =>
  collabTask.value ? Math.floor(collabTask.value.points / collabParticipantCount.value) : 0,
)

function toggleSibling(id: string) {
  const i = collabSelected.value.indexOf(id)
  if (i === -1) collabSelected.value.push(id)
  else collabSelected.value.splice(i, 1)
}

function openTask(task: ChildTaskResponse) {
  if (task.status !== 'AVAILABLE' || completingId.value) return
  if (task.collaborative) {
    collabTask.value = task
    collabStep.value = 1
    collabSelected.value = []
    collabDone.value = false
    return
  }
  markDoneDirect(task)
}

/** Marca la tasca com a feta i refresca la llista. El saldo no puja aquí: els punts només
 * entren quan un pare l'aprova. Torna false si el backend l'ha rebutjat (p. ex. un germà
 * se l'ha endut mentrestant), i en aquest cas la llista també es refresca. */
async function submitCompletion(task: ChildTaskResponse, collaboratorChildIds: string[]) {
  error.value = null
  let completed = false
  try {
    await api.post(`/api/tasks/${task.id}/complete`, { collaboratorChildIds })
    completed = true
  } catch (err) {
    error.value = apiErrorMessage(err)
  }
  await Promise.all([load(), childTasks.refresh()]).catch(() => undefined)
  return completed
}

async function markDoneDirect(task: ChildTaskResponse) {
  completingId.value = task.id
  if (await submitCompletion(task, [])) celebrate(task.id)
  completingId.value = null
}

function collabAlone() {
  if (!collabTask.value) return
  const task = collabTask.value
  closeCollab()
  markDoneDirect(task)
}

async function collabConfirm() {
  if (!collabTask.value || submittingCollab.value) return
  submittingCollab.value = true
  if (await submitCompletion(collabTask.value, collabSelected.value)) collabDone.value = true
  else closeCollab()
  submittingCollab.value = false
}

function closeCollab() {
  // El confeti espera que es tanqui l'assistent: a sota no es veuria.
  if (collabDone.value && collabTask.value) celebrate(collabTask.value.id)
  collabTask.value = null
  collabStep.value = 1
  collabSelected.value = []
  collabDone.value = false
}

onMounted(load)
</script>

<template>
  <div class="tasques">
    <header class="tasques__head">
      <div class="tasques__head-row">
        <div class="tasques__identity">
          <ChildAvatar :color="auth.avatarColor" :icon="auth.avatarIcon" :name="auth.displayName ?? ''" />
          <div>
            <div class="tasques__today">{{ t('tasques.today') }}</div>
            <h1>{{ t('inici.greeting', { name: auth.displayName }) }}</h1>
          </div>
        </div>
        <RouterLink
          v-if="points !== null"
          :to="{ name: 'child-canje' }"
          class="points-pill"
          :class="{ 'pill-pulse': justCompletedId }"
          :aria-label="`${t('tasques.redeemLink')}: ${t('common.pointsValue', { n: points })}`"
        >
          <PointsIcon />
          {{ t('common.pointsValue', { n: points }) }}
        </RouterLink>
      </div>
      <p class="tasques__sub">{{ t('tasques.subtitle') }}</p>
    </header>

    <p v-if="error" class="tasques__error" role="alert">{{ error }}</p>
    <p v-if="!loading && tasks.length === 0" class="tasques__empty">{{ t('tasques.empty') }}</p>

    <div class="tasques__grid">
      <button
        v-for="task in tasks"
        :key="task.id"
        type="button"
        class="task-card"
        :class="[`task-card--${task.status.toLowerCase()}`, { 'card-settle': justCompletedId === task.id }]"
        :disabled="task.status !== 'AVAILABLE' || !!completingId"
        @click="openTask(task)"
      >
        <template v-if="justCompletedId === task.id">
          <span
            v-for="(piece, i) in CONFETTI"
            :key="i"
            aria-hidden="true"
            class="confetto"
            :style="{ background: piece.color, animationDelay: piece.delay, '--dx': `${piece.dx}px`, '--dy': `${piece.dy}px` }"
          />
        </template>
        <span class="task-card__top">
          <span class="task-card__icon" :style="{ background: taskIconColor(task.icon) }"><TaskIcon :name="task.icon" /></span>
          <span v-if="isDone(task)" class="task-card__done">
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 6 9 17l-5-5" /></svg>
            {{ t('tasques.done') }}
          </span>
          <span v-else class="task-card__points">+{{ task.points }}</span>
        </span>
        <span class="task-card__name">{{ task.name }}</span>
        <span v-if="task.status !== 'AVAILABLE'" class="task-card__detail">{{ detail(task) }}</span>
      </button>
    </div>

    <p class="tasques__hint">{{ t('tasques.redeemHint') }}</p>

    <!-- Assistent de col·laboració — tasca amb més d'un fill assignat, 2 pantalles -->
    <div v-if="collabTask" class="collab-overlay">
      <div class="collab-card">
        <template v-if="collabDone">
          <div class="collab-title">{{ t('tasques.collabSentTitle') }}</div>
          <BaseButton variant="primary" @click="closeCollab">{{ t('common.close') }}</BaseButton>
        </template>
        <template v-else-if="collabStep === 1">
          <div class="collab-title">{{ t('tasques.collabAskHelp') }}</div>
          <div class="collab-actions collab-actions--stacked">
            <BaseButton variant="primary" :disabled="!!completingId" @click="collabAlone">{{ t('tasques.collabAlone') }}</BaseButton>
            <BaseButton variant="accent" @click="collabStep = 2">{{ t('tasques.collabHelped') }}</BaseButton>
          </div>
          <button type="button" class="collab-close" @click="closeCollab">{{ t('common.cancel') }}</button>
        </template>
        <template v-else>
          <div class="collab-title">{{ t('tasques.collabWhoHelped') }}</div>
          <div class="collab-chip-row">
            <button
              v-for="sibling in collabTask.coAssignees"
              :key="sibling.childId"
              type="button"
              class="collab-chip"
              :class="{ active: collabSelected.includes(sibling.childId) }"
              @click="toggleSibling(sibling.childId)"
            >
              {{ sibling.displayName }}
            </button>
          </div>
          <p v-if="collabSelected.length > 0" class="collab-hint">
            {{ t('tasques.collabShareHint', { count: collabParticipantCount, points: collabSharePoints }) }}
          </p>
          <div class="collab-actions">
            <BaseButton variant="ghost" @click="collabStep = 1">{{ t('tasques.collabBack') }}</BaseButton>
            <BaseButton variant="primary" :disabled="submittingCollab || collabSelected.length === 0" @click="collabConfirm">
              {{ submittingCollab ? t('common.saving') : t('tasques.collabConfirm') }}
            </BaseButton>
          </div>
        </template>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tasques {
  --spring: linear(0, 0.016 0.5%, 0.06 1%, 0.226 2%, 1.116 5.4%, 1.375 6.6%, 1.527 7.7%, 1.565 8.2%, 1.585 8.8%, 1.581 9.3%, 1.559 9.8%, 1.458 10.9%, 0.937 14.3%, 0.784 15.5%, 0.693 16.6%, 0.67 17.1%, 0.657 17.7%, 0.671 18.7%, 0.729 19.8%, 1.042 23.3%, 1.13 24.5%, 1.182 25.6%, 1.201 26.7%, 1.192 27.7%, 1.156 28.8%, 0.977 32.2%, 0.925 33.4%, 0.894 34.5%, 0.882 35.6%, 0.887 36.6%, 0.907 37.7%, 1.045 42.4%, 1.069 44.5%, 1.059 46.3%, 0.979 50.9%, 0.96 53.4%, 0.966 55.3%, 1.013 59.9%, 1.024 62.3%, 0.986 71.2%, 1.008 79.9%, 0.995 88.9%, 1);

  max-width: 480px;
  margin: 0 auto;
}

@keyframes pillPulse {
  from { transform: scale(1.32); }
  to { transform: scale(1); }
}

@keyframes confettiBurst {
  to {
    transform: translate(calc(-50% + var(--dx)), calc(-50% + var(--dy))) scale(0.3);
    opacity: 0;
  }
}

@keyframes cardSettle {
  0% { transform: scale(1); }
  45% { transform: scale(1.04); }
  100% { transform: scale(1); }
}

.pill-pulse {
  animation: pillPulse 0.5s var(--spring) both;
}

.confetto {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  transform: translate(-50%, -50%);
  animation: confettiBurst 0.7s ease-out both;
}

.card-settle {
  animation: cardSettle 0.5s var(--spring) both;
}

.tasques__head {
  background: var(--primary);
  color: white;
  padding: 20px 20px 28px;
  border-radius: 0 0 28px 28px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.tasques__head-row,
.tasques__identity {
  display: flex;
  align-items: center;
  gap: 10px;
}

.tasques__head-row {
  justify-content: space-between;
}

.tasques__identity {
  min-width: 0;
}

.tasques__head h1 {
  font-size: 19px;
  line-height: 1.2;
  overflow-wrap: anywhere;
}

.tasques__today {
  font-size: 12px;
  opacity: 0.8;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.points-pill {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  background: rgba(255, 255, 255, 0.95);
  color: var(--primary);
  text-decoration: none;
  font-weight: 800;
  font-size: 13px;
  padding: 9px 14px;
  border-radius: 999px;
}

.tasques__sub {
  font-size: 13px;
  opacity: 0.9;
  margin: 0;
}

.tasques__error,
.tasques__empty {
  font-size: 0.85rem;
  margin: 18px 18px 0;
}

.tasques__error {
  color: var(--error);
  font-weight: 700;
}

.tasques__empty {
  color: var(--muted);
}

.tasques__grid {
  padding: 18px;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.tasques__hint {
  padding: 0 20px 18px;
  margin: 0;
  text-align: center;
  font-size: 12px;
  color: var(--muted);
}

.task-card {
  position: relative;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: 16px;
  border: none;
  border-radius: 20px;
  background: white;
  color: var(--text);
  text-align: left;
  box-shadow: 0 2px 10px rgba(42, 33, 69, 0.08);
  cursor: pointer;
  transition: box-shadow 0.15s ease, scale 0.15s ease;
}

.task-card:active:not(:disabled) {
  scale: 0.97;
}

.task-card:disabled {
  cursor: default;
}

.task-card--rejected,
.task-card--claimed_by_others {
  opacity: 0.7;
}

.task-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  width: 100%;
}

.task-card__icon {
  width: 46px;
  height: 46px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
}

.task-card__points {
  background: #fff4d6;
  color: #8a6b00;
  font-weight: 800;
  font-size: 12px;
  padding: 4px 10px;
  border-radius: 999px;
}

.task-card__done {
  display: flex;
  align-items: center;
  gap: 4px;
  color: #157a3f;
  font-weight: 800;
  font-size: 12px;
}

.task-card__name {
  font-family: var(--font-heading);
  font-size: 15px;
  font-weight: 700;
  line-height: 1.2;
  overflow-wrap: anywhere;
}

.task-card__detail {
  font-size: 12px;
  line-height: 1.3;
  color: var(--muted);
}

.points-pill:focus-visible,
.task-card:focus-visible {
  outline: 3px solid var(--accent);
  outline-offset: 2px;
}

@media (prefers-reduced-motion: reduce) {
  .pill-pulse,
  .card-settle {
    animation: none;
  }

  /* Sense animació, les peces quedarien quietes al mig de la targeta. */
  .confetto {
    display: none;
  }
}

.collab-overlay {
  position: fixed;
  inset: 0;
  background: color-mix(in srgb, var(--text) 55%, transparent);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 1.5rem;
  z-index: 50;
}

.collab-card {
  background: white;
  border-radius: 20px;
  padding: 2rem 1.5rem;
  width: 100%;
  max-width: 360px;
  text-align: center;
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.collab-title {
  font-family: var(--font-heading);
  font-weight: 700;
  font-size: 1.15rem;
}

.collab-actions {
  display: flex;
  gap: 0.6rem;
}

.collab-actions--stacked {
  flex-direction: column;
}

.collab-close {
  border: none;
  background: none;
  color: var(--muted);
  font-weight: 700;
  font-size: 0.82rem;
  cursor: pointer;
}

.collab-chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  justify-content: center;
}

.collab-chip {
  font-family: var(--font-heading);
  font-weight: 700;
  font-size: 0.85rem;
  padding: 0.5rem 1rem;
  border-radius: 999px;
  border: 2px solid color-mix(in srgb, var(--primary) 15%, transparent);
  background: white;
  cursor: pointer;
  color: var(--text);
}

.collab-chip.active {
  border-color: var(--primary);
  background: color-mix(in srgb, var(--primary) 10%, white);
  color: var(--primary);
}

.collab-hint {
  font-size: 0.78rem;
  color: var(--muted);
  margin: 0;
}
</style>
