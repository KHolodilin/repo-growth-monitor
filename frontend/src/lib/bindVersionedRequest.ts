/**
 * Applies success/error/settled only when the request generation is still current
 * and the AbortSignal has not fired.
 */
export function bindVersionedRequest<T>(
  request: Promise<T>,
  options: {
    version: number;
    getVersion: () => number;
    signal: AbortSignal;
    onSuccess: (value: T) => void;
    onError: (message: string) => void;
    onSettled: () => void;
  },
): Promise<void> {
  return request
    .then((value) => {
      if (options.version !== options.getVersion() || options.signal.aborted) return;
      options.onSuccess(value);
    })
    .catch((err: unknown) => {
      if (options.version !== options.getVersion() || options.signal.aborted) return;
      options.onError(err instanceof Error ? err.message : String(err));
    })
    .finally(() => {
      if (options.version !== options.getVersion() || options.signal.aborted) return;
      options.onSettled();
    });
}
