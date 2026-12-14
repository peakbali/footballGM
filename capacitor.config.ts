import type { CapacitorConfig } from '@capacitor/cli';

/**
 * Native Android app (Google Play "Peak Football", DESIGN 13.2z / docs/PLAY_STORE.md).
 * The app ships the Play build (`npm run build:play` -> dist-play/: fictional world, season-1 gate) inside the
 * APK, so it runs fully offline. The web version (GitHub Pages) is unchanged.
 */
const config: CapacitorConfig = {
  appId: 'com.peakbali.footballgm',
  appName: 'Peak Football',
  webDir: 'dist-play',
  backgroundColor: '#0b1020',
  // Saves live in the WebView's IndexedDB for this origin (https://localhost). Never change it, or players lose
  // their careers. These are Capacitor's defaults, written out so they are not changed by accident.
  server: { androidScheme: 'https', hostname: 'localhost' },
  plugins: {
    // edge to edge; the notch and gesture-bar sizes come in as --safe-area-inset-* CSS variables (styles.css),
    // which also works on WebViews older than 140. Light icons on the navy bars.
    SystemBars: { insetsHandling: 'css', style: 'DARK', initialViewportFitValueHint: 'cover' },
  },
};

export default config;
