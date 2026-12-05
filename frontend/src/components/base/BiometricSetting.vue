<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import api from '@/services/api'
import { useAuthStore } from '@/stores/auth'
import { forgetBiometric, hasBiometricAccount, isBiometricSupported, storeBiometricPin } from '@/services/biometric'
import { apiErrorMessage } from '@/utils/apiError'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseSwitch from '@/components/base/BaseSwitch.vue'
import type { BiometricStatus } from '@/types/auth'

/** Interruptor "Entrar amb empremta" del propi compte en aquest dispositiu. No es pinta
 *  fora de l'app Android, sense sensor, o si un fill no té el permís d'un adult. */
const { t } = useI18n()
const auth = useAuthStore()

const status = ref<BiometricStatus | null>(null)
const active = ref(false)
const confirming = ref(false)
const pin = ref('')
const error = ref<string | null>(null)
const saving = ref(false)

onMounted(async () => {
  if (!auth.userId || !(await isBiometricSupported())) return
  try {
    const { data } = await api.get<BiometricStatus>('/api/users/me/biometric')
    if (!data.allowed || !data.enabled) await forgetBiometric(auth.userId)
    active.value = hasBiometricAccount(auth.userId)
    status.value = data
  } catch {
    // Sense resposta del servidor no s'ofereix l'opció.
  }
})

function toggle() {
  confirming.value = !confirming.value
  pin.value = ''
  error.value = null
}

function save(enabled: boolean, currentPin: string) {
  return api.patch('/api/users/me/biometric', { enabled, pin: currentPin })
}

async function confirm() {
  const { userId, familyId, role } = auth
  const current = status.value
  if (!current || !userId || !familyId || !role || saving.value) return
  error.value = null
  saving.value = true
  const turningOn = !active.value
  const typedPin = pin.value
  try {
    // Primer el servidor: valida el PIN abans de demanar l'empremta.
    await save(turningOn, typedPin)
    if (turningOn) {
      try {
        await storeBiometricPin(
          { userId, familyId, role, username: current.username, displayName: current.displayName },
          typedPin,
          { title: t('biometric.promptTitle'), cancel: t('common.cancel') },
        )
      } catch {
        if (!current.enabled) await save(false, typedPin)
        error.value = t('biometric.setupFailed')
        return
      }
    } else {
      await forgetBiometric(userId)
    }
    current.enabled = turningOn
    active.value = turningOn
    confirming.value = false
  } catch (err) {
    error.value = apiErrorMessage(err)
  } finally {
    pin.value = ''
    saving.value = false
  }
}
</script>

<template>
  <div v-if="status?.allowed" class="biometric">
    <div class="biometric__row">
      <span>{{ t('biometric.settingLabel') }}</span>
      <BaseSwitch :model-value="active" :aria-label="t('biometric.settingLabel')" @update:model-value="toggle" />
    </div>
    <p class="biometric__help">{{ t('biometric.settingHelp') }}</p>

    <form v-if="confirming" class="biometric__form" @submit.prevent="confirm">
      <label>
        {{ t('biometric.confirmPinLabel') }}
        <input v-model="pin" type="password" inputmode="numeric" pattern="[0-9]*" maxlength="4" required autofocus />
      </label>
      <p v-if="error" class="biometric__error" role="alert">{{ error }}</p>
      <div class="biometric__actions">
        <BaseButton type="submit" variant="primary" :disabled="saving">
          {{ active ? t('biometric.turnOff') : t('biometric.turnOn') }}
        </BaseButton>
        <BaseButton type="button" variant="ghost" :disabled="saving" @click="toggle">{{ t('common.cancel') }}</BaseButton>
      </div>
    </form>
  </div>
</template>

<style scoped>
.biometric {
  background: white;
  padding: 0.9rem 1rem;
  border-radius: 12px;
  margin-bottom: 0.6rem;
  font-size: 0.87rem;
  text-align: left;
}

.biometric__row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.75rem;
}

.biometric__help {
  margin: 0.35rem 0 0;
  font-size: 0.74rem;
  color: var(--muted);
}

.biometric__form {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  margin-top: 0.75rem;
}

.biometric__form label {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
  font-weight: 700;
  font-size: 0.82rem;
}

.biometric__form input {
  font: inherit;
  padding: 0.5rem 0.7rem;
  border-radius: 10px;
  border: 1px solid color-mix(in srgb, var(--text) 15%, transparent);
}

.biometric__error {
  color: var(--error);
  font-size: 0.82rem;
  font-weight: 700;
  margin: 0;
}

.biometric__actions {
  display: flex;
  gap: 0.5rem;
}
</style>
