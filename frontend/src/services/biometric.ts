import { Capacitor } from '@capacitor/core'
import { AccessControl, NativeBiometric } from '@capgo/capacitor-native-biometric'
import type { UserRole } from '@/types/auth'

/** Entrada amb empremta, només a l'app Android. El PIN es xifra amb una clau de l'Android
 *  Keystore que exigeix una empremta per a cada lectura (`accessControl`); l'empremta
 *  l'allibera i després es fa el login normal. Mai desar-lo sense `accessControl`: llavors
 *  es podria llegir sense empremta. */

/** El que cal per fer el login i per pintar el botó. Cap secret: el PIN és al magatzem xifrat. */
export interface BiometricAccount {
  userId: string
  familyId: string
  username: string
  displayName: string
  role: UserRole
}

export interface PromptTexts {
  title: string
  cancel: string
}

const STORAGE_KEY = 'mapaka.biometric'

const serverKey = (userId: string) => `cat.mapaka.app.${userId}`

export async function isBiometricSupported(): Promise<boolean> {
  if (Capacitor.getPlatform() !== 'android') return false
  try {
    // El Keystore només lliga claus a biometria "forta" (a Android, sobretot l'empremta).
    const { strongBiometryIsAvailable } = await NativeBiometric.isAvailable()
    return strongBiometryIsAvailable
  } catch {
    return false
  }
}

export function biometricAccounts(): BiometricAccount[] {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '[]') as BiometricAccount[]
  } catch {
    return []
  }
}

export function hasBiometricAccount(userId: string): boolean {
  return biometricAccounts().some((account) => account.userId === userId)
}

function saveAccounts(accounts: BiometricAccount[]) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(accounts))
}

/** Mostra el diàleg d'empremta; si es cancel·la, llança i no queda res desat. */
export async function storeBiometricPin(account: BiometricAccount, pin: string, texts: PromptTexts) {
  await forgetBiometric(account.userId)
  await NativeBiometric.setCredentials({
    server: serverKey(account.userId),
    username: account.username,
    password: pin,
    // CURRENT_SET: si algú afegeix una empremta nova al dispositiu, la clau s'invalida.
    accessControl: AccessControl.BIOMETRY_CURRENT_SET,
    title: texts.title,
    negativeButtonText: texts.cancel,
  })
  saveAccounts([...biometricAccounts(), account])
}

/** Mostra el diàleg d'empremta i retorna el PIN desat. */
export async function readBiometricPin(userId: string, texts: PromptTexts): Promise<string> {
  const { password } = await NativeBiometric.getSecureCredentials({
    server: serverKey(userId),
    title: texts.title,
    negativeButtonText: texts.cancel,
    maxAttempts: 3,
  })
  return password
}

export async function forgetBiometric(userId: string) {
  if (!hasBiometricAccount(userId)) return
  saveAccounts(biometricAccounts().filter((account) => account.userId !== userId))
  try {
    await NativeBiometric.deleteCredentials({ server: serverKey(userId) })
  } catch {
    // Ja no hi era: la marca local ja s'ha tret.
  }
}

/** Codis del plugin quan `getSecureCredentials` es rebutja. */
export function biometricErrorKind(error: unknown): 'cancelled' | 'stale' | 'failed' {
  const code = Number((error as { code?: string })?.code)
  if (code === 16) return 'cancelled'
  // 21: no hi ha res desat. 0: la clau ja no serveix (p. ex. s'ha afegit una empremta).
  if (code === 21 || code === 0) return 'stale'
  return 'failed'
}
