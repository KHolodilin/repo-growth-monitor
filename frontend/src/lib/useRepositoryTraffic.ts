import { useCallback, useEffect, useRef, useState } from "react";
import type { RepositoryTraffic } from "./api";
import { bindVersionedRequest } from "./bindVersionedRequest";
import type { Period } from "./period";
import { fetchRepositoryTrafficResources } from "./repositoryTrafficBundle";

/**
 * Loads repository traffic independently of Search/Topics. Period and service-path
 * toggles only refresh this hook.
 */
export function useRepositoryTraffic(
  repositoryId: string | undefined,
  period: Period,
  showServicePaths: boolean,
  enabled = true,
) {
  const loadKey = `${repositoryId ?? ""}:${period}:${showServicePaths}:${enabled}`;
  const [seenKey, setSeenKey] = useState(loadKey);
  const [traffic, setTraffic] = useState<RepositoryTraffic | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(enabled && Boolean(repositoryId));
  const requestVersion = useRef(0);
  const abortRef = useRef<AbortController | null>(null);

  if (loadKey !== seenKey) {
    setSeenKey(loadKey);
    setTraffic(null);
    setError(null);
    setLoading(enabled && Boolean(repositoryId));
  }

  const begin = useCallback(() => {
    const version = ++requestVersion.current;
    abortRef.current?.abort();
    const abort = new AbortController();
    abortRef.current = abort;
    return { version, abort };
  }, []);

  const follow = useCallback(
    (version: number, abort: AbortController) => {
      if (!repositoryId) {
        return Promise.resolve();
      }
      return bindVersionedRequest(
        fetchRepositoryTrafficResources(repositoryId, period, showServicePaths, abort.signal),
        {
          version,
          getVersion: () => requestVersion.current,
          signal: abort.signal,
          onSuccess: (next) => {
            setTraffic(next);
            setError(null);
          },
          onError: (message) => setError(message),
          onSettled: () => setLoading(false),
        },
      );
    },
    [period, repositoryId, showServicePaths],
  );

  useEffect(() => {
    if (!enabled || !repositoryId) {
      requestVersion.current += 1;
      abortRef.current?.abort();
      return;
    }
    const { version, abort } = begin();
    void follow(version, abort);
    return () => {
      requestVersion.current += 1;
      abortRef.current?.abort();
    };
  }, [begin, enabled, follow, repositoryId]);

  const reload = useCallback(() => {
    if (!enabled || !repositoryId) {
      return Promise.resolve();
    }
    const { version, abort } = begin();
    setLoading(true);
    return follow(version, abort);
  }, [begin, enabled, follow, repositoryId]);

  return { traffic, error, loading, reload };
}
