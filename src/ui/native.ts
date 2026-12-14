/**
 * Running inside the native Android app (Capacitor, android/) rather than a browser.
 * The app bundles the Play build, so there is no service worker or install prompt, and the system back
 * button is handled natively (store.ts).
 */
import { Capacitor } from '@capacitor/core';

export const isNative: boolean = typeof window !== 'undefined' && Capacitor.isNativePlatform();
