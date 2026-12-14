import { useCallback, useEffect, useRef, useState } from "react";
import { api, type Repository } from "./api";
import { bindVersionedRequest } from "./bindVersionedRequest";

export function fetchRepositoryCard(
  repositoryId: string,
  signal: AbortSignal,
): Promise<Repository> {
  return api<Repository>(`/api/v1/repositories/${repositoryId}`, { signal });
}

/**
 * Loads the repository card with generation + abort guards so navigation and
 * overlapping reloads cannot apply a stale success or error.
 */
export function useRepositoryCard(repositoryId: string | undefined) {
  const enabled = Boolean(repositoryId);
  const loadKey = `${repositoryId ?? ""}:${enabled}`;
  const [seenKey, setSeenKey] = useState(loadKey);
  const [repository, setRepository] = useState<Repository | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(enabled);
  const requestVersion = useRef(0);
  const abortRef = useRef<AbortController | null>(null);

  if (loadKey !== seenKey) {
    setSeenKey(loadKey);
    setRepository(null);
    setError(null);
    setLoading(enabled);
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
      return bindVersionedRequest(fetchRepositoryCard(repositoryId, abort.signal), {
        version,
        getVersion: () => requestVersion.current,
        signal: abort.signal,
        onSuccess: (next) => {
          setRepository(next);
          setError(null);
        },
        onError: (message) => setError(message),
        onSettled: () => setLoading(false),
      });
    },
    [repositoryId],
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

  return { repository, error, loading, reload };
}
