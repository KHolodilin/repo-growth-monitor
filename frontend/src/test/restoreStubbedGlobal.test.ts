import { describe, expect, it, vi } from "vitest";
import { captureGlobalDescriptor, restoreStubbedGlobal } from "./restoreStubbedGlobal";

describe("restoreStubbedGlobal", () => {
  it("restores a previous matchMedia descriptor without touching ResizeObserver", () => {
    const previousMatchMedia = captureGlobalDescriptor("matchMedia");
    const baselineResizeObserver = globalThis.ResizeObserver;
    const stub = vi.fn();
    vi.stubGlobal("matchMedia", stub);
    expect(globalThis.matchMedia).toBe(stub);
    restoreStubbedGlobal("matchMedia", previousMatchMedia);
    expect(globalThis.matchMedia).not.toBe(stub);
    expect(globalThis.ResizeObserver).toBe(baselineResizeObserver);
  });

  it("deletes the property when it was previously absent", () => {
    const marker = "__rgm_test_global_absent__";
    Reflect.deleteProperty(globalThis, marker);
    expect(captureGlobalDescriptor(marker)).toBeUndefined();
    Object.defineProperty(globalThis, marker, { value: 1, configurable: true, writable: true });
    restoreStubbedGlobal(marker, undefined);
    expect(Object.getOwnPropertyDescriptor(globalThis, marker)).toBeUndefined();
  });
});
