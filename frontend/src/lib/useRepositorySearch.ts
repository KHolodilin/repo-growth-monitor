import { useCallback, useEffect, useRef, useState } from "react";
import { api, type SearchHistory } from "./api";
import { bindVersionedRequest } from "./bindVersionedRequest";

export function fetchRepositorySearch(
  repositoryId: string,
  signal: AbortSignal,
): Promise<SearchHistory[]> {
  return api<SearchHistory[]>(
    `/api/v1/repositories/${repositoryId}/search-queries?include=history`,
    { signal },
  );
}

/**
 * Loads Search Visibility independently of Traffic period / service-path params.
 */
export function useRepositorySearch(repositoryId: string | undefined, enabled = true) {
  const loadKey = `${repositoryId ?? ""}:${enabled}`;
  const [seenKey, setSeenKey] = useState(loadKey);
  const [visibility, setVisibility] = useState<SearchHistory[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(enabled && Boolean(repositoryId));
  const requestVersion = useRef(0);
  const abortRef = useRef<AbortController | null>(null);

  if (loadKey !== seenKey) {
    setSeenKey(loadKey);
    setVisibility([]);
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
      return bindVersionedRequest(fetchRepositorySearch(repositoryId, abort.signal), {
        version,
        getVersion: () => requestVersion.current,
        signal: abort.signal,
        onSuccess: (rows) => {
          setVisibility(rows);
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

  return { visibility, error, loading, reload };
}
