import { useCallback, useEffect, useRef, useState } from "react";
import { api, type TopicHistory } from "./api";
import { bindVersionedRequest } from "./bindVersionedRequest";

export type RepositoryTopicsBundle = {
  plainTopics: TopicHistory[];
  languageTopics: TopicHistory[];
};

export function fetchRepositoryTopics(
  repositoryId: string,
  signal: AbortSignal,
): Promise<RepositoryTopicsBundle> {
  return Promise.all([
    api<TopicHistory[]>(
      `/api/v1/repositories/${repositoryId}/topic-watches?scope=all&include=history`,
      { signal },
    ),
    api<TopicHistory[]>(
      `/api/v1/repositories/${repositoryId}/topic-watches?scope=language&include=history`,
      { signal },
    ),
  ]).then(([plainTopics, languageTopics]) => ({ plainTopics, languageTopics }));
}

/**
 * Loads Topics Visibility independently of Traffic period / service-path params.
 */
export function useRepositoryTopics(repositoryId: string | undefined, enabled = true) {
  const loadKey = `${repositoryId ?? ""}:${enabled}`;
  const [seenKey, setSeenKey] = useState(loadKey);
  const [plainTopics, setPlainTopics] = useState<TopicHistory[]>([]);
  const [languageTopics, setLanguageTopics] = useState<TopicHistory[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(enabled && Boolean(repositoryId));
  const requestVersion = useRef(0);
  const abortRef = useRef<AbortController | null>(null);

  if (loadKey !== seenKey) {
    setSeenKey(loadKey);
    setPlainTopics([]);
    setLanguageTopics([]);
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
      return bindVersionedRequest(fetchRepositoryTopics(repositoryId, abort.signal), {
        version,
        getVersion: () => requestVersion.current,
        signal: abort.signal,
        onSuccess: (bundle) => {
          setPlainTopics(bundle.plainTopics);
          setLanguageTopics(bundle.languageTopics);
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

  return { plainTopics, languageTopics, error, loading, reload };
}
