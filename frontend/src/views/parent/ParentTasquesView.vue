<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import api from '@/services/api'
import { useAuthStore } from '@/stores/auth'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseCard from '@/components/base/BaseCard.vue'
import BaseSwitch from '@/components/base/BaseSwitch.vue'
import PointsStepper from '@/components/base/PointsStepper.vue'
import TaskIcon from '@/components/base/TaskIcon.vue'
import { apiErrorMessage } from '@/utils/apiError'
import { TASK_ICON_KEYS, TASK_TEMPLATES, taskIconColor } from '@/utils/taskIcons'
import type { ChildDetailResponse, IncompleteTaskResponse, RecurrenceType, TaskManagementResponse, TaskRequest } from '@/types/parent'

const { t } = useI18n()
const auth = useAuthStore()

const tasks = ref<TaskManagementResponse[]>([])
const children = ref<ChildDetailResponse[]>([])
const loading = ref(true)
const viewMode = ref<'tasks' | 'incomplete'>('tasks')
const incompleteTasks = ref<IncompleteTaskResponse[]>([])
const applyingPenaltyKey = ref<string | null>(null)
const confirmingDeleteId = ref<string | null>(null)
const deletingId = ref<string | null>(null)
const deleteError = ref<string | null>(null)

const editingId = ref<string | null>(null)
const formOpen = ref(false)
const formCard = ref<HTMLElement | null>(null)
const saving = ref(false)
const formError = ref<string | null>(null)

const DEFAULT_PENALTY = 10

const emptyForm = (): TaskRequest => ({
  name: '', description: '', icon: null, requiresApproval: true, recurrenceType: 'DAILY',
  points: 15, penaltyPoints: DEFAULT_PENALTY, childIds: [],
})
const form = reactive<TaskRequest>(emptyForm())
const hasPenalty = ref(false)

// CUSTOM es comporta igual que "cada dia": només surt si la tasca que s'edita ja la tenia.
const recurrences = computed<RecurrenceType[]>(() => {
  const base: RecurrenceType[] = ['NONE', 'DAILY', 'WEEKLY', 'MONTHLY']
  return form.recurrenceType === 'CUSTOM' ? [...base, 'CUSTOM'] : base
})

// Un fill desactivat no pot fer tasques noves, però no es treu sol d'una que ja tenia.
const assignableChildren = computed(() => children.value.filter((c) => c.active || form.childIds.includes(c.childId)))

async function load() {
  const familyId = auth.familyId
  if (!familyId) return
  const [tasksRes, childrenRes] = await Promise.all([
    // Una tasca eliminada queda de baixa al servidor per conservar-ne l'historial: aquí no surt.
    api.get<TaskManagementResponse[]>('/api/tasks', { params: { active: true } }),
    api.get<ChildDetailResponse[]>(`/api/families/${familyId}/children/detail`),
  ])
  tasks.value = tasksRes.data
  children.value = childrenRes.data
  loading.value = false
}

async function loadIncomplete() {
  const { data } = await api.get<IncompleteTaskResponse[]>('/api/tasks/incomplete')
  incompleteTasks.value = data
}

async function showIncomplete() {
  viewMode.value = 'incomplete'
  formOpen.value = false
  await loadIncomplete()
}

async function applyPenalty(item: IncompleteTaskResponse) {
  const key = `${item.taskId}-${item.childId}`
  if (applyingPenaltyKey.value) return
  applyingPenaltyKey.value = key
  try {
    await api.post(`/api/tasks/${item.taskId}/children/${item.childId}/apply-penalty`)
    incompleteTasks.value = incompleteTasks.value.filter((i) => `${i.taskId}-${i.childId}` !== key)
  } finally {
    applyingPenaltyKey.value = null
  }
}

async function openForm() {
  viewMode.value = 'tasks'
  formError.value = null
  formOpen.value = true
  await nextTick()
  formCard.value?.scrollIntoView({ block: 'start' })
}

function startCreate() {
  editingId.value = null
  Object.assign(form, emptyForm())
  hasPenalty.value = false
  openForm()
}

function startEdit(task: TaskManagementResponse) {
  editingId.value = task.id
  Object.assign(form, {
    name: task.name, description: task.description, icon: task.icon,
    requiresApproval: task.requiresApproval, recurrenceType: task.recurrenceType,
    points: task.points, penaltyPoints: task.penaltyPoints || DEFAULT_PENALTY,
    childIds: task.assignedChildren.map((c) => c.childId),
  })
  hasPenalty.value = task.penaltyPoints > 0
  openForm()
}

function applyTemplate(template: (typeof TASK_TEMPLATES)[number]) {
  form.name = t(`tasques.template.${template.key}`)
  form.icon = template.icon
  form.points = template.points
}

function toggleChild(childId: string) {
  const index = form.childIds.indexOf(childId)
  if (index === -1) form.childIds.push(childId)
  else form.childIds.splice(index, 1)
}

async function submitForm() {
  formError.value = null
  if (!form.name.trim()) {
    formError.value = t('tasques.missingName')
    return
  }
  if (form.childIds.length === 0) {
    formError.value = t('tasques.missingChild')
    return
  }
  saving.value = true
  const payload: TaskRequest = { ...form, penaltyPoints: hasPenalty.value ? form.penaltyPoints : 0 }
  try {
    if (editingId.value) {
      await api.patch(`/api/tasks/${editingId.value}`, payload)
    } else {
      await api.post('/api/tasks', payload)
    }
    formOpen.value = false
    await load()
  } catch (err) {
    formError.value = apiErrorMessage(err)
  } finally {
    saving.value = false
  }
}

function askDelete(taskId: string) {
  deleteError.value = null
  confirmingDeleteId.value = taskId
}

async function deleteTask(task: TaskManagementResponse) {
  if (deletingId.value) return
  deletingId.value = task.id
  deleteError.value = null
  try {
    await api.delete(`/api/tasks/${task.id}`)
    tasks.value = tasks.value.filter((other) => other.id !== task.id)
    confirmingDeleteId.value = null
    if (editingId.value === task.id) formOpen.value = false
  } catch (err) {
    deleteError.value = apiErrorMessage(err)
  } finally {
    deletingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="tasques-parent">
    <h1>{{ t('nav.tasques') }}</h1>
    <p class="tasques-parent__sub">{{ t('tasques.parentSubtitle') }}</p>

    <div class="tasques-parent__filters">
      <button type="button" :class="{ active: viewMode === 'tasks' }" @click="viewMode = 'tasks'">{{ t('tasques.filterAll') }}</button>
      <button type="button" :class="{ active: viewMode === 'incomplete' }" @click="showIncomplete">{{ t('tasques.filterIncomplete') }}</button>
    </div>

    <template v-if="viewMode === 'incomplete'">
      <p v-if="incompleteTasks.length === 0" class="tasques-parent__empty">{{ t('tasques.incompleteEmpty') }}</p>
      <BaseCard v-for="item in incompleteTasks" :key="`${item.taskId}-${item.childId}`" class="task-card">
        <div class="task-card__head">
          <div class="task-card__info">
            <div class="task-card__name">{{ item.taskName }}</div>
            <div class="task-card__children">{{ item.childDisplayName }}</div>
          </div>
          <BaseButton
            variant="danger"
            :disabled="!!applyingPenaltyKey"
            @click="applyPenalty(item)"
          >
            {{ applyingPenaltyKey === `${item.taskId}-${item.childId}` ? t('common.saving') : t('tasques.applyPenalty') }}
          </BaseButton>
        </div>
        <div class="task-card__points">
          <span class="task-card__penalty">{{ t('common.pointsLoss', { n: item.penaltyPoints }) }}</span>
        </div>
      </BaseCard>
    </template>

    <template v-else>
      <p v-if="!loading && tasks.length === 0" class="tasques-parent__empty">{{ t('tasques.parentEmpty') }}</p>

      <BaseCard v-for="task in tasks" :key="task.id" class="task-card">
        <div class="task-card__head">
          <span class="task-card__icon" :style="{ background: taskIconColor(task.icon) }"><TaskIcon :name="task.icon" :size="20" /></span>
          <div class="task-card__info">
            <div class="task-card__name">{{ task.name }}</div>
            <div class="task-card__children">
              {{ task.assignedChildren.length ? task.assignedChildren.map((c) => c.displayName).join(', ') : t('tasques.noneAssigned') }}
            </div>
          </div>
          <div class="task-card__actions">
            <BaseButton variant="accent" @click="startEdit(task)">{{ t('fills.edit') }}</BaseButton>
            <BaseButton variant="danger" @click="askDelete(task.id)">{{ t('tasques.delete') }}</BaseButton>
          </div>
        </div>
        <div class="task-card__points">
          <span>{{ t('common.pointsGain', { n: task.points }) }}</span>
          <span v-if="task.penaltyPoints > 0" class="task-card__penalty">{{ t('common.pointsLoss', { n: task.penaltyPoints }) }}</span>
        </div>
        <div v-if="confirmingDeleteId === task.id" class="task-card__confirm">
          <p>{{ t('tasques.deleteConfirm', { name: task.name }) }}</p>
          <p v-if="deleteError" class="tasques-parent__error" role="alert">{{ deleteError }}</p>
          <div class="task-card__actions">
            <BaseButton variant="danger" :disabled="!!deletingId" @click="deleteTask(task)">{{ deletingId ? t('common.saving') : t('tasques.deleteConfirmYes') }}</BaseButton>
            <BaseButton variant="ghost" :disabled="!!deletingId" @click="confirmingDeleteId = null">{{ t('common.cancel') }}</BaseButton>
          </div>
        </div>
      </BaseCard>

      <div v-if="formOpen" ref="formCard" class="task-form-card">
        <h2 class="task-form-card__head">{{ editingId ? t('tasques.editTask') : t('tasques.newTask') }}</h2>

        <form class="task-form" @submit.prevent="submitForm">
          <div v-if="!editingId">
            <span id="tplLabel" class="field-label">{{ t('tasques.templatesLabel') }}</span>
            <div class="tpl-scroller" role="group" aria-labelledby="tplLabel" tabindex="0">
              <button v-for="tpl in TASK_TEMPLATES" :key="tpl.key" type="button" class="tpl-chip" @click="applyTemplate(tpl)">
                <span class="tpl-chip__icon" :style="{ background: taskIconColor(tpl.icon) }"><TaskIcon :name="tpl.icon" :size="15" :stroke-width="2.4" /></span>
                <span>{{ t(`tasques.template.${tpl.key}`) }}</span>
              </button>
            </div>
          </div>

          <div>
            <label class="field-label" for="taskName">{{ t('tasques.nameLabel') }}</label>
            <input id="taskName" v-model="form.name" type="text" maxlength="150" :placeholder="t('tasques.namePlaceholder')" />
          </div>

          <div>
            <span id="iconLabel" class="field-label">{{ t('tasques.iconLabel') }}</span>
            <div class="icon-row" role="group" aria-labelledby="iconLabel">
              <button
                v-for="icon in TASK_ICON_KEYS"
                :key="icon"
                type="button"
                class="icon-option"
                :class="{ active: form.icon === icon }"
                :aria-label="t(`tasques.icon.${icon}`)"
                :aria-pressed="form.icon === icon"
                @click="form.icon = icon"
              >
                <TaskIcon :name="icon" :size="20" />
              </button>
            </div>
          </div>

          <div>
            <span class="field-label">{{ t('tasques.pointsLabel') }}</span>
            <PointsStepper v-model="form.points" large :label="t('tasques.pointsLabel')" />
          </div>

          <div class="penalty-box">
            <div class="penalty-box__row">
              <span id="penaltyLabel" class="penalty-box__title">{{ t('tasques.penaltySwitch') }}</span>
              <BaseSwitch v-model="hasPenalty" aria-labelledby="penaltyLabel" />
            </div>
            <template v-if="hasPenalty">
              <div class="penalty-box__row penalty-box__row--detail">
                <span>{{ t('tasques.penaltyPointsLabel') }}</span>
                <PointsStepper v-model="form.penaltyPoints" :label="t('tasques.penaltyPointsLabel')" />
              </div>
              <p class="task-form__hint">{{ t('tasques.penaltyHint') }}</p>
            </template>
          </div>

          <div>
            <span id="recLabel" class="field-label">{{ t('tasques.recurrenceLabel') }}</span>
            <div class="rec-row" role="group" aria-labelledby="recLabel">
              <button
                v-for="r in recurrences"
                :key="r"
                type="button"
                class="choice"
                :class="{ active: form.recurrenceType === r }"
                :aria-pressed="form.recurrenceType === r"
                @click="form.recurrenceType = r"
              >
                {{ t(`tasques.recurrence${r}`) }}
              </button>
            </div>
          </div>

          <div>
            <span id="childLabel" class="field-label">{{ t('tasques.assignLabel') }}</span>
            <div class="child-row" role="group" aria-labelledby="childLabel">
              <button
                v-for="child in assignableChildren"
                :key="child.childId"
                type="button"
                class="choice choice--pill"
                :class="{ active: form.childIds.includes(child.childId) }"
                :aria-pressed="form.childIds.includes(child.childId)"
                @click="toggleChild(child.childId)"
              >
                {{ child.displayName }}
              </button>
            </div>
            <p v-if="form.childIds.length > 1" class="task-form__hint task-form__hint--spaced">{{ t('tasques.sharedHint') }}</p>
          </div>

          <p v-if="formError" class="tasques-parent__error" role="alert">{{ formError }}</p>
          <div class="task-form__actions">
            <BaseButton type="button" variant="ghost" :disabled="saving" @click="formOpen = false">{{ t('common.cancel') }}</BaseButton>
            <BaseButton type="submit" variant="primary" :disabled="saving">
              {{ saving ? t('common.saving') : t('common.save') }}
            </BaseButton>
          </div>
        </form>
      </div>
      <BaseButton v-else variant="accent" class="tasques-parent__add" @click="startCreate">+ {{ t('tasques.newTask') }}</BaseButton>
    </template>
  </div>
</template>

<style scoped>
.tasques-parent {
  max-width: 680px;
  margin: 0 auto;
  padding: 1.75rem 1.5rem 2.5rem;
}

.tasques-parent__sub {
  color: var(--muted);
  font-size: 0.88rem;
  margin: 0 0 1.1rem;
}

.tasques-parent__filters {
  display: inline-flex;
  flex-wrap: wrap;
  background: color-mix(in srgb, var(--text) 6%, transparent);
  border-radius: 999px;
  padding: 0.2rem;
  margin-bottom: 1.1rem;
}

.tasques-parent__filters button {
  border: none;
  background: transparent;
  padding: 0.4rem 0.9rem;
  border-radius: 999px;
  font-family: var(--font-heading);
  font-weight: 700;
  font-size: 0.78rem;
  color: var(--muted);
  cursor: pointer;
}

.tasques-parent__filters button.active {
  background: var(--primary);
  color: white;
}

.tasques-parent__empty {
  color: var(--muted);
  font-size: 0.85rem;
}

.tasques-parent__error {
  color: var(--error);
  font-size: 0.85rem;
  font-weight: 700;
  margin: 0;
}

.tasques-parent__add {
  margin-top: 0.5rem;
}

.task-card {
  margin-bottom: 0.75rem;
}

.task-card__confirm {
  margin-top: 0.75rem;
  padding-top: 0.75rem;
  border-top: 1px solid color-mix(in srgb, var(--text) 8%, transparent);
}

.task-card__confirm p {
  font-size: 0.85rem;
  margin: 0 0 0.6rem;
}

.task-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.6rem 0.75rem;
}

.task-card__icon {
  width: 40px;
  height: 40px;
  flex: 0 0 auto;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
}

.task-card__info {
  flex: 1 1 8rem;
  min-width: 0;
}

.task-card__name {
  font-family: var(--font-heading);
  font-weight: 700;
  font-size: 0.95rem;
  overflow-wrap: anywhere;
}

.task-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}

.task-card__points {
  display: flex;
  gap: 0.75rem;
  font-size: 0.85rem;
  font-weight: 700;
  color: var(--primary);
  margin-top: 0.5rem;
}

.task-card__penalty {
  color: var(--error);
}

.task-card__children {
  font-size: 0.78rem;
  color: var(--muted);
}

.task-form-card {
  margin-top: 0.5rem;
  border-radius: 20px;
  overflow: hidden;
  background: color-mix(in srgb, var(--bg) 60%, white);
  box-shadow: 0 2px 12px -4px color-mix(in srgb, var(--text) 12%, transparent);
  scroll-margin-top: 0.5rem;
}

.task-form-card__head {
  background: var(--primary);
  color: white;
  font-size: 19px;
  padding: 16px 20px;
}

.task-form {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding: 18px;
}

/* Sense això, la fila de plantilles eixamplaria tot el formulari en lloc de desplaçar-se. */
.task-form > div {
  min-width: 0;
}

.field-label {
  display: block;
  font-size: 13px;
  font-weight: 700;
  margin-bottom: 6px;
}

.task-form input[type='text'] {
  font: inherit;
  font-size: 16px;
  width: 100%;
  padding: 11px 14px;
  border: 1.5px solid #e1def0;
  border-radius: 12px;
  background: white;
}

.task-form input[type='text']:focus {
  outline: 2px solid var(--primary);
  outline-offset: 1px;
}

.tpl-scroller {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  scroll-snap-type: x proximity;
  padding-bottom: 2px;
}

.tpl-chip {
  flex: 0 0 auto;
  scroll-snap-align: start;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px 8px 8px;
  border-radius: 999px;
  border: 1.5px solid #e7e4f2;
  background: white;
  color: var(--text);
  font-size: 12px;
  font-weight: 700;
  white-space: nowrap;
  cursor: pointer;
}

.tpl-chip__icon {
  width: 28px;
  height: 28px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
}

.icon-row {
  display: flex;
  gap: 10px;
}

.icon-option {
  width: 46px;
  height: 46px;
  border-radius: 13px;
  border: 2px solid #e7e4f2;
  background: #efecf9;
  color: var(--muted);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.icon-option.active {
  border-color: var(--primary);
  background: var(--primary);
  color: white;
}

.penalty-box {
  background: white;
  border-radius: 14px;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.penalty-box__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.penalty-box__title {
  font-size: 14px;
  font-weight: 700;
}

.penalty-box__row--detail {
  border-top: 1px solid #f0eef8;
  padding-top: 12px;
  font-size: 13px;
  color: var(--muted);
}

.penalty-box__row--detail :deep(.points-stepper) {
  color: var(--text);
}

.rec-row,
.child-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.choice {
  flex: 1 1 auto;
  padding: 10px 6px;
  border-radius: 12px;
  border: none;
  background: white;
  color: var(--text);
  font-size: 13px;
  font-weight: 700;
  cursor: pointer;
}

.choice--pill {
  flex: 0 0 auto;
  padding: 9px 16px;
  border-radius: 999px;
}

.choice.active {
  background: var(--primary);
  color: white;
}

.tpl-scroller:focus-visible,
.tpl-chip:focus-visible,
.icon-option:focus-visible,
.choice:focus-visible {
  outline: 3px solid var(--accent);
  outline-offset: 2px;
}

.task-form__hint {
  font-size: 0.75rem;
  color: var(--muted);
  margin: 0;
}

.task-form__hint--spaced {
  margin-top: 0.6rem;
}

.task-form__actions {
  display: flex;
  gap: 0.5rem;
}
</style>
