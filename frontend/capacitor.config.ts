import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'cat.mapaka.app',
  appName: 'Mapaka',
  webDir: 'dist',
  // Sense registres natius: Capacitor escriu al logcat els paràmetres de cada crida a un
  // plugin, i en activar l'empremta un d'aquests paràmetres és el PIN.
  loggingBehavior: 'none'
};

export default config;
