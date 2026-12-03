import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { Button, Card, Skeleton } from "../components/ui";
import { useAuth } from "../lib/AuthContext";
import {
  addUserGitHubToken,
  deleteUserGitHubToken,
  getUserGitHubAccess,
  getUserGitHubCheck,
  isUserCheckInProgress,
  replaceUserGitHubToken,
  startUserGitHubCheck,
  type UserGitHubAccessConnection,
} from "../lib/userGitHubAccessApi";

const emptyForm = { token: "", expiresAt: "" };

export default function UserGitHubAccessPage() {
  const { me, loading: authLoading, refresh } = useAuth();
  const [connection, setConnection] = useState<UserGitHubAccessConnection | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [form, setForm] = useState(emptyForm);
  const [saving, setSaving] = useState(false);
  const [checking, setChecking] = useState(false);

  const load = useCallback(async () => {
    setError(null);
    try {
      setConnection(await getUserGitHubAccess());
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load GitHub access");
      setConnection({ configured: false, credential: null });
    }
  }, []);

  useEffect(() => {
    // Defer load so the effect does not set state synchronously (react-hooks/set-state-in-effect).
    if (authLoading || !me.authenticated) {
      return;
    }
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => {
      window.clearTimeout(timer);
    };
  }, [authLoading, me.authenticated, load]);

  useEffect(() => {
    const state = connection?.credential?.lastCheck?.state;
    const checkId = connection?.credential?.lastCheck?.id;
    if (!checkId || !isUserCheckInProgress(state)) return;
    const timer = window.setInterval(() => {
      void getUserGitHubCheck(checkId)
        .then((check) => {
          setConnection((prev) => {
            if (!prev?.credential) return prev;
            return {
              ...prev,
              credential: {
                ...prev.credential,
                lastCheck: {
                  id: check.checkId,
                  credentialVersion: check.credentialVersion,
                  state: check.state,
                  checkedAt: check.checkedAt,
                  resultCode: check.resultCode,
                  summary: check.summary,
                },
              },
            };
          });
        })
        .catch(() => undefined);
    }, 2000);
    return () => window.clearInterval(timer);
  }, [connection?.credential?.lastCheck?.id, connection?.credential?.lastCheck?.state]);

  if (authLoading) {
    return <Skeleton className="h-40 w-full" />;
  }

  if (!me.authenticated) {
    return (
      <section className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">Sign in required</h1>
        <a href={me.loginUrl || "/login"} className="text-primary underline">
          Sign in
        </a>
      </section>
    );
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setSaving(true);
    setError(null);
    try {
      const next =
        connection?.configured && connection.credential
          ? await replaceUserGitHubToken({
              token: form.token,
              expiresAt: form.expiresAt || null,
              expectedVersion: connection.credential.version,
            })
          : await addUserGitHubToken({
              token: form.token,
              expiresAt: form.expiresAt || null,
            });
      setConnection(next);
      setForm(emptyForm);
      await refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save token");
    } finally {
      setSaving(false);
    }
  }

  return (
    <section className="mx-auto max-w-xl space-y-4 py-6">
      <div className="space-y-1">
        <h1 className="text-2xl font-semibold">Personal GitHub access</h1>
        <p className="text-sm text-muted-foreground">
          Store a PAT for your cabinet only. Owner-admin tokens stay separate.{" "}
          <Link to="/me" className="text-primary underline">
            Back to repositories
          </Link>
        </p>
      </div>
      {error ? (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      ) : null}
      {connection == null ? (
        <Skeleton className="h-40 w-full" />
      ) : (
        <Card className="space-y-4 p-6">
          {connection.configured && connection.credential ? (
            <div className="space-y-2 text-sm">
              <p>
                <span className="font-medium">{connection.credential.name}</span> · version{" "}
                {connection.credential.version}
              </p>
              {connection.credential.lastCheck ? (
                <p className="text-muted-foreground">
                  Last check: {connection.credential.lastCheck.state}
                  {connection.credential.lastCheck.summary
                    ? ` — ${connection.credential.lastCheck.summary}`
                    : ""}
                </p>
              ) : (
                <p className="text-muted-foreground">Not checked yet.</p>
              )}
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  className="border border-border bg-card text-foreground hover:bg-muted"
                  disabled={checking}
                  onClick={() => {
                    setChecking(true);
                    void startUserGitHubCheck()
                      .then(() => load())
                      .catch((err: unknown) => {
                        setError(err instanceof Error ? err.message : "Check failed");
                      })
                      .finally(() => setChecking(false));
                  }}
                >
                  {checking ? "Starting…" : "Check access"}
                </Button>
                <Button
                  type="button"
                  className="border border-border bg-card text-foreground hover:bg-muted"
                  onClick={() => {
                    void deleteUserGitHubToken()
                      .then(() => load())
                      .then(() => refresh())
                      .catch((err: unknown) => {
                        setError(err instanceof Error ? err.message : "Delete failed");
                      });
                  }}
                >
                  Remove token
                </Button>
              </div>
            </div>
          ) : (
            <p className="text-sm text-muted-foreground">No personal token configured.</p>
          )}
          <form
            className="space-y-3"
            onSubmit={(event) => {
              void onSubmit(event);
            }}
          >
            <label className="block space-y-1 text-sm">
              <span>Personal access token</span>
              <input
                className="w-full rounded-md border px-3 py-2"
                type="password"
                autoComplete="off"
                required
                value={form.token}
                onChange={(event) => setForm((prev) => ({ ...prev, token: event.target.value }))}
              />
            </label>
            <label className="block space-y-1 text-sm">
              <span>Expires at (optional ISO)</span>
              <input
                className="w-full rounded-md border px-3 py-2"
                type="text"
                value={form.expiresAt}
                onChange={(event) =>
                  setForm((prev) => ({ ...prev, expiresAt: event.target.value }))
                }
              />
            </label>
            <Button type="submit" disabled={saving}>
              {saving ? "Saving…" : connection.configured ? "Replace token" : "Save token"}
            </Button>
          </form>
        </Card>
      )}
    </section>
  );
}
