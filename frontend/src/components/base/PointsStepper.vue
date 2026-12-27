<script setup lang="ts">
import { useI18n } from 'vue-i18n'

const props = withDefaults(defineProps<{ modelValue: number; step?: number; label: string; large?: boolean }>(), {
  step: 5,
  large: false,
})
const emit = defineEmits<{ 'update:modelValue': [value: number] }>()
const { t } = useI18n()

function change(delta: number) {
  emit('update:modelValue', Math.max(props.step, props.modelValue + delta))
}
</script>

<template>
  <div class="points-stepper" :class="{ 'points-stepper--large': large }" role="group" :aria-label="label">
    <button type="button" :disabled="modelValue <= step" :aria-label="t('common.stepDown', { label, n: step })" @click="change(-step)">−</button>
    <span aria-live="polite">{{ large ? t('common.pointsValue', { n: modelValue }) : modelValue }}</span>
    <button type="button" :aria-label="t('common.stepUp', { label, n: step })" @click="change(step)">+</button>
  </div>
</template>

<style scoped>
.points-stepper {
  display: flex;
  align-items: center;
  gap: 14px;
}

.points-stepper button {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: none;
  background: #efecf9;
  color: var(--primary);
  font-weight: 800;
  cursor: pointer;
}

.points-stepper button:disabled {
  opacity: 0.45;
  cursor: default;
}

.points-stepper button:focus-visible {
  outline: 3px solid var(--accent);
  outline-offset: 2px;
}

.points-stepper span {
  min-width: 40px;
  text-align: center;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.points-stepper--large {
  background: white;
  border-radius: 14px;
  padding: 10px 16px;
}

.points-stepper--large button {
  width: 36px;
  height: 36px;
  font-size: 18px;
}

.points-stepper--large span {
  flex: 1;
  font-family: var(--font-heading);
  font-size: 20px;
}
</style>
