import type { RouteLocationNormalized, Router } from 'vue-router'

/** No es demana una comprovació nova si l'última és més recent que això. */
const MIN_CHECK_INTERVAL_MS = 60_000

/** Els fluxos públics (registre, recuperació de PIN, sessió de pantalla) guarden l'estat en
 * memòria entre passos: recarregar-los a mig fer obligaria a tornar a començar. */
function canReloadOn(route: RouteLocationNormalized) {
  return !route.meta.public || route.name === 'login'
}

/**
 * Actualització automàtica de l'app web (Safari/PWA/navegador). L'iPhone manté l'app oberta en
 * memòria durant dies, així que comprovar si hi ha versió nova només en carregar no n'hi ha prou:
 * també es comprova cada cop que torna a primer pla.
 *
 * Quan la versió nova ja està activa, la pàgina es recarrega sola — però només si ningú no hi ha
 * tocat res des que hi va entrar. Si no (un formulari a mitges, un assistent obert), s'espera
 * que canviï de pantalla.
 */
export async function setupAppUpdate(router: Router) {
  let touched = false
  let reloadPending = false

  const markTouched = () => (touched = true)
  for (const type of ['click', 'input', 'keydown']) {
    window.addEventListener(type, markTouched, { capture: true, passive: true })
  }

  function reloadIfSafe() {
    if (reloadPending && !touched && canReloadOn(router.currentRoute.value)) window.location.reload()
  }

  router.afterEach((to, from, failure) => {
    if (failure || to.path === from.path) return
    touched = false
    reloadIfSafe()
  })

  // La versió nova ja ha esborrat de la cache els fitxers de l'antiga: si la pantalla de destí
  // encara no s'havia carregat, falla la navegació i cal entrar-hi amb una càrrega completa.
  router.onError((_error, to) => {
    if (reloadPending) window.location.assign(to.fullPath)
  })

  const { registerSW } = await import('virtual:pwa-register')
  registerSW({
    immediate: true,
    onNeedReload() {
      reloadPending = true
      reloadIfSafe()
    },
    onRegisteredSW(_url, registration) {
      if (!registration) return
      let lastCheck = Date.now()
      document.addEventListener('visibilitychange', () => {
        if (document.visibilityState !== 'visible' || Date.now() - lastCheck < MIN_CHECK_INTERVAL_MS) return
        lastCheck = Date.now()
        // Sense connexió simplement es torna a provar la pròxima vegada.
        registration.update().catch(() => undefined)
      })
    },
  })
}
