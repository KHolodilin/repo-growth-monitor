import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Button, Card, Skeleton } from "../components/ui";
import { useAuth } from "../lib/AuthContext";
import {
  listUserRepositories,
  refreshUserRepositories,
  setUserRepositoryTracking,
  type UserMembershipRepository,
} from "../lib/userGitHubAccessApi";

/** Personal cabinet home: empty CTA, discover list, and tracking toggles. */
export default function UserCabinetPage() {
  const { me, loading: authLoading, refresh } = useAuth();
  const [repos, setRepos] = useState<UserMembershipRepository[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [refreshing, setRefreshing] = useState(false);

  const load = useCallback(async () => {
    setError(null);
    try {
      setRepos(await listUserRepositories());
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load repositories");
      setRepos([]);
    }
  }, []);

  useEffect(() => {
    // Skip sync resets for the empty CTA (react-hooks/set-state-in-effect).
    if (authLoading || !me.authenticated || !me.githubAccessConfigured) {
      return;
    }
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => {
      window.clearTimeout(timer);
    };
  }, [authLoading, me.authenticated, me.githubAccessConfigured, load]);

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

  if (!me.githubAccessConfigured) {
    return (
      <section className="space-y-4 py-8">
        <h1 className="text-2xl font-semibold">Your repositories</h1>
        <p className="max-w-xl text-sm text-muted-foreground">
          Connect a personal GitHub token to discover repositories you can track. This cabinet stays
          private to your account — admin fixtures are not shown here.
        </p>
        <Link
          to="/me/github-access"
          className="inline-flex h-10 items-center justify-center rounded-md bg-primary px-4 text-sm font-medium text-primary-foreground"
        >
          Add GitHub token
        </Link>
      </section>
    );
  }

  return (
    <section className="space-y-4 py-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold">Your repositories</h1>
          <p className="text-sm text-muted-foreground">
            Tracked: {me.trackedRepositoryCount}.{" "}
            <Link to="/me/github-access" className="text-primary underline">
              Manage token
            </Link>
          </p>
        </div>
        <Button
          type="button"
          className="border border-border bg-card text-foreground hover:bg-muted"
          disabled={refreshing}
          onClick={() => {
            setRefreshing(true);
            void refreshUserRepositories()
              .then(() => load())
              .then(() => refresh())
              .catch((err: unknown) => {
                setError(err instanceof Error ? err.message : "Refresh failed");
              })
              .finally(() => setRefreshing(false));
          }}
        >
          {refreshing ? "Refreshing…" : "Discover repositories"}
        </Button>
      </div>
      {error ? (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      ) : null}
      {repos == null ? (
        <Skeleton className="h-40 w-full" />
      ) : repos.length === 0 ? (
        <Card className="p-6 text-sm text-muted-foreground">
          No repositories discovered yet. Run discovery after connecting a token with repository
          access.
        </Card>
      ) : (
        <ul className="divide-y rounded-md border">
          {repos.map((repo) => (
            <li
              key={repo.id}
              className="flex flex-wrap items-center justify-between gap-3 px-4 py-3"
            >
              <div>
                <p className="font-medium">{repo.fullName}</p>
                <p className="text-xs text-muted-foreground">
                  {repo.visibility}
                  {repo.accountAccessible ? "" : " · inaccessible"}
                </p>
              </div>
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={repo.trackingEnabled}
                  disabled={busyId === repo.id}
                  onChange={(event) => {
                    const enabled = event.target.checked;
                    setBusyId(repo.id);
                    void setUserRepositoryTracking(repo.id, enabled)
                      .then((updated) => {
                        setRepos((prev) =>
                          (prev ?? []).map((row) => (row.id === updated.id ? updated : row)),
                        );
                        return refresh();
                      })
                      .catch((err: unknown) => {
                        setError(err instanceof Error ? err.message : "Tracking update failed");
                      })
                      .finally(() => setBusyId(null));
                  }}
                />
                Track
              </label>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
