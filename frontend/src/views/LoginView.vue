<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import api from '@/services/api'
import { useAuthStore } from '@/stores/auth'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseCard from '@/components/base/BaseCard.vue'
import MapakaLogo from '@/components/base/MapakaLogo.vue'
import LanguageSwitcher from '@/components/base/LanguageSwitcher.vue'
import { apiErrorMessage } from '@/utils/apiError'
import {
  biometricAccounts,
  biometricErrorKind,
  forgetBiometric,
  isBiometricSupported,
  readBiometricPin,
  type BiometricAccount,
} from '@/services/biometric'
import type { BiometricStatus, FamilySummary, LoginProfile, UserRole } from '@/types/auth'

const { t } = useI18n()
const router = useRouter()
const auth = useAuthStore()

const mode = ref<'adult' | 'child'>('adult')
const loading = ref(false)
const error = ref<string | null>(null)

// --- Família → perfil → PIN, igual per a tots dos rols (Prompt 6) ---
const step = ref<'biometric' | 'family' | 'profile' | 'pin'>('family')
const familyQuery = ref('')
const familyResults = ref<FamilySummary[]>([])
const selectedFamily = ref<FamilySummary | null>(null)
const profiles = ref<LoginProfile[]>([])
const selectedProfile = ref<LoginProfile | null>(null)
const pin = ref('')

const familySearching = ref(false)
const familySearchError = ref<string | null>(null)

let searchTimeout: ReturnType<typeof setTimeout>
watch(familyQuery, (q) => {
  clearTimeout(searchTimeout)
  familySearchError.value = null
  if (q.trim().length < 2) {
    familyResults.value = []
    familySearching.value = false
    return
  }
  familySearching.value = true
  searchTimeout = setTimeout(async () => {
    try {
      const { data } = await api.get<FamilySummary[]>('/api/families/lookup', { params: { q } })
      familyResults.value = data
    } catch (err) {
      familyResults.value = []
      familySearchError.value = apiErrorMessage(err)
    } finally {
      familySearching.value = false
    }
  }, 300)
})

function profilesForMode(all: LoginProfile[], targetMode: 'adult' | 'child'): LoginProfile[] {
  const role: UserRole = targetMode === 'adult' ? 'PARENT' : 'CHILD'
  return all.filter((profile) => profile.role === role)
}

async function selectFamily(family: FamilySummary) {
  error.value = null
  selectedFamily.value = family
  loading.value = true
  try {
    const { data } = await api.get<LoginProfile[]>(`/api/families/${family.id}/login-profiles`)
    profiles.value = data
    step.value = 'profile'
  } finally {
    loading.value = false
  }
}

function selectProfile(profile: LoginProfile) {
  selectedProfile.value = profile
  pin.value = ''
  error.value = null
  step.value = 'pin'
}

function backTo(target: 'family' | 'profile') {
  error.value = null
  step.value = target
}

async function submitPin() {
  if (!selectedFamily.value || !selectedProfile.value) return
  error.value = null
  loading.value = true
  try {
    await auth.login({
      familyId: selectedFamily.value.id,
      username: selectedProfile.value.username,
      password: pin.value,
    })
    await goHome()
  } catch (err) {
    error.value = apiErrorMessage(err)
  } finally {
    loading.value = false
  }
}

// --- Empremta (només app Android); el PIN sempre queda com a alternativa ---
const fingerprintAccounts = ref<BiometricAccount[]>([])

onMounted(async () => {
  if (!(await isBiometricSupported())) return
  fingerprintAccounts.value = biometricAccounts()
  const [first, ...others] = fingerprintAccounts.value
  if (!first || step.value !== 'family' || familyQuery.value) return
  step.value = 'biometric'
  // Amb un sol compte el diàleg surt sol; amb diversos, primer cal triar qui entra.
  if (!others.length) await loginWithFingerprint(first)
})

function usePinInstead() {
  switchMode(mode.value)
}

function showFingerprint() {
  error.value = null
  step.value = 'biometric'
}

async function forgetFingerprint(userId: string, message: string) {
  await forgetBiometric(userId)
  fingerprintAccounts.value = biometricAccounts()
  switchMode(mode.value)
  error.value = message
}

async function loginWithFingerprint(account: BiometricAccount) {
  if (loading.value) return
  error.value = null
  loading.value = true
  try {
    let storedPin: string
    try {
      storedPin = await readBiometricPin(account.userId, {
        title: t('biometric.loginAs', { name: account.displayName }),
        cancel: t('biometric.usePin'),
      })
    } catch (err) {
      const kind = biometricErrorKind(err)
      if (kind === 'cancelled') usePinInstead()
      else if (kind === 'stale') await forgetFingerprint(account.userId, t('biometric.setupLost'))
      else error.value = t('biometric.readFailed')
      return
    }

    try {
      await auth.login({ familyId: account.familyId, username: account.username, password: storedPin })
    } catch (err) {
      // PIN canviat: s'esborra de seguida, perquè reintentar-lo acabaria bloquejant el compte.
      const code = (err as { response?: { data?: { code?: string } } }).response?.data?.code
      if (code === 'INVALID_CREDENTIALS') await forgetFingerprint(account.userId, t('biometric.pinChanged'))
      else error.value = apiErrorMessage(err)
      return
    }

    // Si mentrestant s'ha desactivat o un adult ha retirat el permís, aquí s'oblida.
    try {
      const { data } = await api.get<BiometricStatus>('/api/users/me/biometric')
      if (!data.allowed || !data.enabled) await forgetBiometric(account.userId)
    } catch {
      // Es tornarà a comprovar el pròxim cop.
    }
    await goHome()
  } finally {
    loading.value = false
  }
}

async function goHome() {
  await router.push(auth.role === 'PARENT' ? { name: 'parent-resum' } : { name: 'child-inici' })
}

function switchMode(next: 'adult' | 'child') {
  mode.value = next
  error.value = null
  step.value = 'family'
  familyQuery.value = ''
  familyResults.value = []
  selectedFamily.value = null
  selectedProfile.value = null
}

const visibleProfiles = () => profilesForMode(profiles.value, mode.value)
</script>

<template>
  <div class="login">
    <MapakaLogo class="login__brand" />

    <div class="login__toggle">
      <button type="button" :class="{ active: mode === 'child' }" @click="switchMode('child')">{{ t('login.childToggle') }}</button>
      <button type="button" :class="{ active: mode === 'adult' }" @click="switchMode('adult')">{{ t('login.adultToggle') }}</button>
    </div>

    <BaseCard class="login__card">
      <div class="login__form">
        <template v-if="step === 'biometric'">
          <BaseButton
            v-for="account in fingerprintAccounts"
            :key="account.userId"
            type="button"
            variant="accent"
            :disabled="loading"
            @click="loginWithFingerprint(account)"
          >
            {{ t('biometric.loginAs', { name: account.displayName }) }}
          </BaseButton>
          <p v-if="error" class="login__error" role="alert">{{ error }}</p>
          <button type="button" class="login__forgot login__link text-link-underline" @click="usePinInstead">
            {{ t('biometric.usePin') }}
          </button>
        </template>

        <template v-else-if="step === 'family'">
          <p v-if="error" class="login__error" role="alert">{{ error }}</p>
          <button
            v-if="fingerprintAccounts.length"
            type="button"
            class="login__forgot login__link text-link-underline"
            @click="showFingerprint"
          >
            {{ t('biometric.useFingerprint') }}
          </button>
          <label>
            {{ t('login.familyNameLabel') }}
            <input v-model="familyQuery" type="text" :placeholder="t('login.familyNamePlaceholder')" autocomplete="off" />
          </label>
          <p class="login__code-hint">{{ t('login.familyCodeHint') }}</p>
          <p v-if="familySearching" class="login__search-status">{{ t('login.searching') }}</p>
          <p v-else-if="familySearchError" class="login__search-status login__search-status--error">{{ familySearchError }}</p>
          <ul v-if="familyResults.length" class="login__list">
            <li v-for="family in familyResults" :key="family.id">
              <button type="button" @click="selectFamily(family)">
                {{ family.name }}
                <span class="login__list-code">{{ family.familyCode }}</span>
              </button>
            </li>
          </ul>
        </template>

        <template v-else-if="step === 'profile'">
          <button type="button" class="login__back" @click="backTo('family')">← {{ t('login.changeFamily') }}</button>
          <p class="login__prompt">{{ t('login.whoAreYou') }}</p>
          <ul v-if="visibleProfiles().length" class="login__profiles">
            <li v-for="profile in visibleProfiles()" :key="profile.username">
              <button type="button" class="login__profile" @click="selectProfile(profile)">
                <img v-if="profile.avatar" :src="profile.avatar" alt="" />
                <span v-else class="login__profile-fallback">{{ profile.displayName.charAt(0) }}</span>
                <span>{{ profile.displayName }}</span>
              </button>
            </li>
          </ul>
          <p v-else class="login__empty">
            {{ mode === 'adult' ? t('login.emptyAdults') : t('login.emptyChildren') }}
          </p>
        </template>

        <template v-else>
          <button type="button" class="login__back" @click="backTo('profile')">
            ← {{ t('login.notMe', { name: selectedProfile?.displayName }) }}
          </button>
          <form @submit.prevent="submitPin">
            <label>
              {{ t('login.pinLabel', { name: selectedProfile?.displayName }) }}
              <input v-model="pin" type="password" inputmode="numeric" pattern="[0-9]*" maxlength="4" required autofocus />
            </label>
            <p v-if="error" class="login__error">{{ error }}</p>
            <BaseButton type="submit" variant="accent" :disabled="loading">
              {{ loading ? t('login.submitting') : t('login.submit') }}
            </BaseButton>
          </form>
          <RouterLink :to="{ name: 'recover-request' }" class="login__forgot text-link-underline">{{ t('login.forgotPin') }}</RouterLink>
        </template>
      </div>
    </BaseCard>

    <RouterLink v-if="step === 'family'" :to="{ name: 'register-family' }" class="login__register text-link-underline">
      {{ t('login.registerCta') }}
    </RouterLink>

    <LanguageSwitcher />
  </div>
</template>

<style scoped>
.login {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 1.5rem;
  padding: 2rem 1.5rem;
}

.login__toggle {
  display: inline-flex;
  background: color-mix(in srgb, var(--text) 6%, transparent);
  border-radius: 999px;
  padding: 0.25rem;
}

.login__toggle button {
  border: none;
  background: transparent;
  padding: 0.5rem 1.25rem;
  border-radius: 999px;
  font-family: var(--font-heading);
  font-weight: 700;
  color: var(--muted);
  cursor: pointer;
  transition:
    background 0.2s ease,
    color 0.2s ease;
}

.login__toggle button.active {
  background: var(--primary);
  color: white;
}

.login__card {
  width: 100%;
  max-width: 360px;
}

.login__form {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.login__form form {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.login__form label {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  font-weight: 700;
  font-size: 0.9rem;
}

.login__form input {
  font: inherit;
  padding: 0.65rem 0.85rem;
  border-radius: 12px;
  border: 1px solid color-mix(in srgb, var(--text) 15%, transparent);
  background: white;
}

.login__error {
  color: var(--error);
  font-size: 0.85rem;
  font-weight: 700;
  margin: 0;
}

.login__empty {
  color: var(--muted);
  font-size: 0.85rem;
  margin: 0;
}

.login__search-status {
  font-size: 0.82rem;
  color: var(--muted);
  margin: 0;
}

.login__search-status--error {
  color: var(--error);
  font-weight: 700;
}

.login__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
}

.login__list button {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  text-align: left;
  padding: 0.6rem 0.85rem;
  border-radius: 12px;
  border: none;
  background: color-mix(in srgb, var(--primary) 8%, transparent);
  font-weight: 700;
  cursor: pointer;
}

.login__list-code {
  font-size: 0.7rem;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--muted);
  flex-shrink: 0;
}

.login__code-hint {
  font-size: 0.76rem;
  color: var(--muted);
  margin: -0.5rem 0 0;
}

.login__prompt {
  font-family: var(--font-heading);
  font-weight: 700;
  margin: 0;
}

.login__profiles {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(90px, 1fr));
  gap: 0.75rem;
}

.login__profile {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.4rem;
  border: none;
  background: none;
  cursor: pointer;
  font-weight: 700;
  color: var(--text);
}

.login__profile img,
.login__profile-fallback {
  width: 56px;
  height: 56px;
  border-radius: 999px;
  object-fit: cover;
  background: var(--accent);
  display: flex;
  align-items: center;
  justify-content: center;
  font-family: var(--font-heading);
  font-size: 1.4rem;
}

.login__back {
  align-self: flex-start;
  border: none;
  background: none;
  color: var(--muted);
  font-weight: 700;
  cursor: pointer;
  padding: 0;
  transition: color 0.15s ease;
}

.login__back:hover {
  color: var(--text);
}

@media (prefers-reduced-motion: reduce) {
  .login__back {
    transition: none;
  }
}

.login__forgot {
  align-self: center;
  font-size: 0.8rem;
  font-weight: 700;
  color: var(--muted);
  text-decoration: none;
}

.login__link {
  border: none;
  background: none;
  padding: 0;
  cursor: pointer;
}

.login__register {
  font-size: 0.85rem;
  font-weight: 700;
  color: var(--primary);
  text-decoration: none;
}
</style>
