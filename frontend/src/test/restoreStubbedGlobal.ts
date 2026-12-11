/**
 * Restores one window/global property that a test stubbed, without calling
 * vi.unstubAllGlobals() (which would also wipe setup.tsx baselines like ResizeObserver).
 */
export function restoreStubbedGlobal(name: string, previous: PropertyDescriptor | undefined) {
  const target = globalThis as Record<string, unknown>;
  if (previous === undefined) {
    Reflect.deleteProperty(target, name);
    return;
  }
  Object.defineProperty(target, name, previous);
}

export function captureGlobalDescriptor(name: string): PropertyDescriptor | undefined {
  return Object.getOwnPropertyDescriptor(globalThis, name);
}
