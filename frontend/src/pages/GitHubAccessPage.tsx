import { CheckCircle2, Info, KeyRound, Lock, ExternalLink } from "lucide-react";
import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { Link, Navigate, useParams } from "react-router-dom";
import { Button, Card, Skeleton } from "../components/ui";
import { ApiError } from "../lib/api";
import { useAuth } from "../lib/AuthContext";
import {
  addOwnerGitHubToken,
  deleteOwnerGitHubToken,
  getOwnerGitHubAccess,
  getOwnerGitHubCheck,
  isCheckInProgress,
  listAdminOwners,
  loginUrlWithContinue,
  ownersWithGitHubAccess,
  replaceOwnerGitHubToken,
  startOwnerGitHubCheck,
  type AdminOwner,
  type OwnerGitHubAccessConnection,
  type OwnerGitHubCredential,
} from "../lib/ownerGitHubAccessApi";
import {
  formatExpires,
  formatLastChecked,
  mergeCheckIntoConnection,
  statusCopy,
} from "../lib/ownerGitHubAccessFormat";

const CREATE_TOKEN_URL = "https://github.com/settings/personal-access-tokens/new";
const SETUP_GUIDE_URL =
  "https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens#creating-a-fine-grained-personal-access-token";
const TRAFFIC_DOCS_URL = "https://docs.github.com/en/rest/metrics/traffic";

const PERMISSIONS: { name: string; access: string; highlight?: boolean }[] = [
  { name: "Metadata", access: "Read" },
  { name: "Contents", access: "Read" },
  { name: "Issues", access: "Read" },
  { name: "Pull requests", access: "Read" },
  { name: "Administration", access: "Read", highlight: true },
];

type LoadState = "loading" | "ready" | "error" | "forbidden" | "missing";
type Mode = "view" | "replace" | "remove-confirm";

const emptyForm = {
  name: "",
  description: "",
  token: "",
  expiresAt: "",
};

/** Entry: `/admin/github-access` — none / redirect one / picker many. */
export function GitHubAccessEntryPage() {
  const { me, loading: authLoading } = useAuth();
  const [owners, setOwners] = useState<AdminOwner[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [retryKey, setRetryKey] = useState(0);

  useEffect(() => {
    if (authLoading) {
      return;
    }
    if (!me.authenticated) {
      setOwners([]);
      setError(null);
      return;
    }
    let cancelled = false;
    setOwners(null);
    setError(null);
    void listAdminOwners()
      .then((rows) => {
        if (!cancelled) {
          setOwners(ownersWithGitHubAccess(rows));
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load owners");
          setOwners([]);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [authLoading, me.authenticated, me.userId, retryKey]);

  if (authLoading || (me.authenticated && owners === null && !error)) {
    return (
      <div className="space-y-4" aria-busy="true">
        <Skeleton className="h-8 w-48" />
        <Skeleton className="h-4 w-80 max-w-full" />
        <Skeleton className="h-40 w-full" />
      </div>
    );
  }

  if (!me.authenticated) {
    const continueTo = "/admin/github-access";
    const href = loginUrlWithContinue(me.loginUrl, continueTo);
    return (
      <section role="alert" className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">Sign in required</h1>
        <p className="text-sm text-muted-foreground">
          Sign in to manage GitHub access for your owners.
        </p>
        <a href={href} className="inline-flex text-primary underline">
          Sign in
        </a>
      </section>
    );
  }

  if (error) {
    return (
      <section role="alert" className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">GitHub access</h1>
        <p className="text-sm text-red-600">{error}</p>
        <Button type="button" onClick={() => setRetryKey((value) => value + 1)}>
          Retry
        </Button>
      </section>
    );
  }

  const list = owners ?? [];
  if (list.length === 0) {
    return (
      <section className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">GitHub access</h1>
        <p className="text-sm text-muted-foreground">
          You do not have admin access to any GitHub owners.
        </p>
      </section>
    );
  }

  if (list.length === 1) {
    return (
      <Navigate
        to={`/admin/owners/${encodeURIComponent(list[0].login)}/github-access`}
        replace
      />
    );
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">GitHub access</h1>
        <p className="text-sm text-muted-foreground">
          Choose an owner to manage its GitHub token.
        </p>
      </div>
      <Card className="space-y-2 p-0 overflow-hidden">
        <ul className="divide-y">
          {list.map((owner) => (
            <li key={owner.id}>
              <Link
                to={`/admin/owners/${encodeURIComponent(owner.login)}/github-access`}
                className="flex items-center justify-between gap-3 px-5 py-3 text-sm hover:bg-muted"
              >
                <span className="font-medium text-foreground">{owner.login}</span>
                <span className="text-muted-foreground">{owner.type}</span>
              </Link>
            </li>
          ))}
        </ul>
      </Card>
    </div>
  );
}

/** Owner page: `/admin/owners/:owner/github-access`. */
export function GitHubAccessPage() {
  const { owner: ownerParam = "" } = useParams<{ owner: string }>();
  const { me, loading: authLoading } = useAuth();
  const ownerLogin = ownerParam.trim();

  const [loadState, setLoadState] = useState<LoadState>("loading");
  const [loadError, setLoadError] = useState<string | null>(null);
  const [connection, setConnection] = useState<OwnerGitHubAccessConnection | null>(null);
  const [mode, setMode] = useState<Mode>("view");
  const [form, setForm] = useState(emptyForm);
  const [formError, setFormError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [checking, setChecking] = useState(false);
  const [checkNotice, setCheckNotice] = useState<string | null>(null);
  const [retryKey, setRetryKey] = useState(0);

  const requestId = useRef(0);
  const pollAbort = useRef<AbortController | null>(null);

  const clearSecretFields = useCallback(() => {
    setForm((prev) => ({ ...prev, token: "" }));
  }, []);

  const resetSensitiveState = useCallback(() => {
    pollAbort.current?.abort();
    pollAbort.current = null;
    setConnection(null);
    setMode("view");
    setForm(emptyForm);
    setFormError(null);
    setActionError(null);
    setCheckNotice(null);
    setSaving(false);
    setChecking(false);
  }, []);

  // Clear secrets on logout or owner change.
  const authKey = me.authenticated ? me.userId ?? "auth" : "guest";
  const [seenAuthKey, setSeenAuthKey] = useState(authKey);
  const [seenOwner, setSeenOwner] = useState(ownerLogin);
  if (authKey !== seenAuthKey || ownerLogin !== seenOwner) {
    setSeenAuthKey(authKey);
    setSeenOwner(ownerLogin);
    resetSensitiveState();
    setLoadState("loading");
    setLoadError(null);
  }

  const applyConnection = useCallback((next: OwnerGitHubAccessConnection) => {
    setConnection(next);
    setMode("view");
    setForm(emptyForm);
    setFormError(null);
  }, []);

  const pollCheck = useCallback(
    async (login: string, checkId: string, generation: number) => {
      pollAbort.current?.abort();
      const abort = new AbortController();
      pollAbort.current = abort;
      setChecking(true);
      try {
        for (;;) {
          if (abort.signal.aborted || generation !== requestId.current) {
            return;
          }
          const check = await getOwnerGitHubCheck(login, checkId, abort.signal);
          if (generation !== requestId.current) {
            return;
          }
          setConnection((prev) => mergeCheckIntoConnection(prev, check));
          if (!isCheckInProgress(check.state)) {
            setChecking(false);
            return;
          }
          await sleep(2000, abort.signal);
        }
      } catch (err) {
        if (abort.signal.aborted || generation !== requestId.current) {
          return;
        }
        setChecking(false);
        setActionError(err instanceof Error ? err.message : "Check status failed");
      }
    },
    [],
  );

  const reload = useCallback(async () => {
    if (!ownerLogin) {
      setLoadState("missing");
      setLoadError("Owner is required.");
      return;
    }
    const generation = ++requestId.current;
    pollAbort.current?.abort();
    setLoadState("loading");
    setLoadError(null);
    setActionError(null);
    setCheckNotice(null);
    try {
      const next = await getOwnerGitHubAccess(ownerLogin);
      if (generation !== requestId.current) {
        return;
      }
      applyConnection(next);
      setLoadState("ready");
      const last = next.credential?.lastCheck;
      if (last && isCheckInProgress(last.state)) {
        void pollCheck(ownerLogin, last.id, generation);
      }
    } catch (err) {
      if (generation !== requestId.current) {
        return;
      }
      if (err instanceof ApiError && err.status === 404) {
        setLoadState("missing");
        setLoadError("This owner is unavailable.");
        return;
      }
      if (err instanceof ApiError && (err.status === 401 || err.status === 403)) {
        setLoadState("forbidden");
        setLoadError(err.message || "Access denied");
        return;
      }
      setLoadState("error");
      setLoadError(err instanceof Error ? err.message : "Failed to load GitHub access");
      setConnection(null);
    }
  }, [applyConnection, ownerLogin, pollCheck]);

  useEffect(() => {
    if (authLoading || !me.authenticated || !ownerLogin) {
      return;
    }
    void reload();
    return () => {
      requestId.current += 1;
      pollAbort.current?.abort();
    };
  }, [authLoading, me.authenticated, ownerLogin, reload, retryKey]);

  useEffect(() => {
    return () => {
      pollAbort.current?.abort();
    };
  }, []);

  async function onSaveAndCheck(event: FormEvent) {
    event.preventDefault();
    setFormError(null);
    setActionError(null);
    setCheckNotice(null);
    const name = form.name.trim();
    const token = form.token.trim();
    if (!name) {
      setFormError("Enter a name.");
      return;
    }
    if (!token) {
      setFormError("Paste a personal access token.");
      return;
    }
    setSaving(true);
    try {
      const credential = connection?.credential;
      let next: OwnerGitHubAccessConnection;
      if (mode === "replace" && credential) {
        next = await replaceOwnerGitHubToken(ownerLogin, {
          token,
          expiresAt: form.expiresAt.trim() || null,
          expectedVersion: credential.version,
        });
      } else {
        next = await addOwnerGitHubToken(ownerLogin, {
          name,
          description: form.description.trim() || null,
          token,
          expiresAt: form.expiresAt.trim() || null,
        });
      }
      clearSecretFields();
      applyConnection(next);
      try {
        const started = await startOwnerGitHubCheck(ownerLogin);
        const generation = ++requestId.current;
        setConnection((prev) =>
          mergeCheckIntoConnection(prev, {
            id: started.checkId,
            credentialVersion: next.credential?.version ?? 0,
            state: started.state,
            checkedAt: null,
            resultCode: null,
            summary: null,
          }),
        );
        void pollCheck(ownerLogin, started.checkId, generation);
      } catch (checkErr) {
        setCheckNotice(
          checkErr instanceof Error
            ? `Saved, not checked. ${checkErr.message}`
            : "Saved, not checked.",
        );
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        setFormError(err.message || "This connection was updated by someone else. Reload and try again.");
        return;
      }
      setFormError(err instanceof Error ? err.message : "Save failed");
    } finally {
      setSaving(false);
      clearSecretFields();
    }
  }

  async function onCheckAccess() {
    setActionError(null);
    setCheckNotice(null);
    setChecking(true);
    try {
      const started = await startOwnerGitHubCheck(ownerLogin);
      const generation = ++requestId.current;
      setConnection((prev) =>
        mergeCheckIntoConnection(prev, {
          id: started.checkId,
          credentialVersion: prev?.credential?.version ?? 0,
          state: started.state,
          checkedAt: null,
          resultCode: null,
          summary: null,
        }),
      );
      void pollCheck(ownerLogin, started.checkId, generation);
    } catch (err) {
      setChecking(false);
      setActionError(err instanceof Error ? err.message : "Could not start access check");
    }
  }

  async function onConfirmRemove() {
    setActionError(null);
    setSaving(true);
    try {
      await deleteOwnerGitHubToken(ownerLogin);
      applyConnection({
        owner: connection?.owner ?? { id: 0, login: ownerLogin },
        configured: false,
        credential: null,
      });
      setCheckNotice(null);
    } catch (err) {
      setActionError(err instanceof Error ? err.message : "Remove failed");
    } finally {
      setSaving(false);
    }
  }

  function startReplace() {
    const credential = connection?.credential;
    setMode("replace");
    setForm({
      name: credential?.name ?? "",
      description: credential?.description ?? "",
      token: "",
      expiresAt: "",
    });
    setFormError(null);
    setActionError(null);
  }

  function cancelReplace() {
    setMode("view");
    setForm(emptyForm);
    setFormError(null);
  }

  if (authLoading) {
    return <p role="status">Checking access…</p>;
  }

  if (!me.authenticated) {
    const path = `/admin/owners/${encodeURIComponent(ownerLogin)}/github-access`;
    const href = loginUrlWithContinue(me.loginUrl, path);
    return (
      <section role="alert" className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">Sign in required</h1>
        <p className="text-sm text-muted-foreground">
          Sign in to manage GitHub access for this owner.
        </p>
        <a href={href} className="inline-flex text-primary underline">
          Sign in
        </a>
      </section>
    );
  }

  if (loadState === "loading") {
    return (
      <div className="space-y-4" aria-busy="true" data-testid="github-access-skeleton">
        <Skeleton className="h-8 w-48" />
        <Skeleton className="h-4 w-96 max-w-full" />
        <Skeleton className="h-64 w-full" />
      </div>
    );
  }

  if (loadState === "error") {
    return (
      <section role="alert" className="space-y-3 py-8">
        <PageHeader />
        <p className="text-sm text-red-600">{loadError}</p>
        <Button type="button" onClick={() => setRetryKey((value) => value + 1)}>
          Retry
        </Button>
      </section>
    );
  }

  if (loadState === "forbidden" || loadState === "missing") {
    return (
      <section role="alert" className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">GitHub access</h1>
        <p className="text-sm text-muted-foreground">
          {loadError ?? "You cannot manage GitHub access for this owner."}
        </p>
      </section>
    );
  }

  const credential = connection?.credential ?? null;
  const configured = Boolean(connection?.configured && credential);
  const showAddForm = !configured || mode === "replace";

  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <PageHeader />
        {!configured && mode === "view" && (
          <span className="inline-flex rounded-full bg-muted px-2.5 py-0.5 text-xs font-medium text-muted-foreground">
            No token added
          </span>
        )}
      </div>

      {actionError && (
        <p role="alert" className="text-sm text-red-600">
          {actionError}
        </p>
      )}
      {checkNotice && (
        <p role="status" className="text-sm text-amber-900">
          {checkNotice}
        </p>
      )}

      {mode === "remove-confirm" && configured && (
        <Card className="space-y-4">
          <h2 className="text-lg font-semibold">Remove token?</h2>
          <ul className="list-disc space-y-1 pl-5 text-sm text-muted-foreground">
            <li>Removing this token stops collection for this owner.</li>
            <li>Saved history is kept.</li>
            <li>Revoke the original token separately in GitHub.</li>
          </ul>
          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              className="bg-red-600 text-white hover:opacity-90"
              disabled={saving}
              onClick={() => void onConfirmRemove()}
            >
              Remove token
            </Button>
            <Button
              type="button"
              className="bg-card text-foreground hover:bg-muted"
              disabled={saving}
              onClick={() => setMode("view")}
            >
              Cancel
            </Button>
          </div>
        </Card>
      )}

      {showAddForm && mode !== "remove-confirm" && (
        <Card className="overflow-hidden p-0">
          <div className="grid gap-0 lg:grid-cols-[minmax(0,1.1fr)_minmax(0,0.9fr)]">
            <div className="space-y-5 p-5 sm:p-6">
              <div>
                <h2 className="text-lg font-semibold">
                  {mode === "replace" ? "Replace GitHub token" : "Add your GitHub token"}
                </h2>
                <p className="mt-1 text-sm text-muted-foreground">
                  {mode === "replace"
                    ? "Paste a new token. Name and description stay the same until you save."
                    : "Connect GitHub to collect repository traffic and growth metrics."}
                </p>
              </div>
              <TokenForm
                form={form}
                formError={formError}
                saving={saving}
                replaceMode={mode === "replace"}
                onChange={setForm}
                onSubmit={(event) => void onSaveAndCheck(event)}
                onCancel={mode === "replace" ? cancelReplace : undefined}
              />
            </div>
            <HowToCreateTokenPanel />
          </div>
          <PrivateByDefaultBanner />
        </Card>
      )}

      {configured && mode === "view" && credential && (
        <SavedTokenCard
          ownerLogin={connection?.owner.login ?? ownerLogin}
          credential={credential}
          checking={checking}
          onCheck={() => void onCheckAccess()}
          onReplace={startReplace}
          onRemove={() => setMode("remove-confirm")}
        />
      )}
    </div>
  );
}

function PageHeader() {
  return (
    <div>
      <h1 className="text-2xl font-semibold">GitHub access</h1>
      <p className="text-sm text-muted-foreground">
        Manage the token used to collect data for your repositories.
      </p>
    </div>
  );
}

function TokenForm({
  form,
  formError,
  saving,
  replaceMode,
  onChange,
  onSubmit,
  onCancel,
}: {
  form: typeof emptyForm;
  formError: string | null;
  saving: boolean;
  replaceMode: boolean;
  onChange: (next: typeof emptyForm) => void;
  onSubmit: (event: FormEvent) => void;
  onCancel?: () => void;
}) {
  return (
    <form className="space-y-4" onSubmit={onSubmit}>
      {!replaceMode && (
        <>
          <Field label="Name" htmlFor="github-token-name">
            <input
              id="github-token-name"
              className="w-full rounded-md border bg-card px-3 py-2 text-sm"
              placeholder="e.g. northstar · primary"
              value={form.name}
              autoComplete="off"
              onChange={(event) => onChange({ ...form, name: event.target.value })}
            />
          </Field>
          <Field label="Description (optional)" htmlFor="github-token-description">
            <textarea
              id="github-token-description"
              className="min-h-20 w-full rounded-md border bg-card px-3 py-2 text-sm"
              placeholder="What will this token be used for?"
              value={form.description}
              onChange={(event) => onChange({ ...form, description: event.target.value })}
            />
          </Field>
        </>
      )}
      <Field label="Personal access token" htmlFor="github-token-secret">
        <input
          id="github-token-secret"
          type="password"
          className="w-full rounded-md border bg-card px-3 py-2 text-sm"
          placeholder="Paste a new token."
          value={form.token}
          autoComplete="new-password"
          onChange={(event) => onChange({ ...form, token: event.target.value })}
        />
        <p className="mt-1.5 flex items-start gap-1.5 text-xs text-muted-foreground">
          <Lock className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden="true" />
          After saving, this token cannot be viewed or copied.
        </p>
      </Field>
      <Field label="Expiration (optional)" htmlFor="github-token-expires">
        <input
          id="github-token-expires"
          type="date"
          className="w-full rounded-md border bg-card px-3 py-2 text-sm"
          placeholder="Select a date."
          value={form.expiresAt}
          onChange={(event) => onChange({ ...form, expiresAt: event.target.value })}
        />
      </Field>
      {formError && (
        <p role="alert" className="text-xs text-red-700">
          {formError}
        </p>
      )}
      <div className="flex flex-wrap items-center gap-3">
        <Button type="submit" disabled={saving}>
          Save and check
        </Button>
        {onCancel && (
          <Button
            type="button"
            className="bg-card text-foreground hover:bg-muted"
            disabled={saving}
            onClick={onCancel}
          >
            Cancel
          </Button>
        )}
        <span className="text-xs text-muted-foreground">The access check runs after saving.</span>
      </div>
    </form>
  );
}

function Field({
  label,
  htmlFor,
  children,
}: {
  label: string;
  htmlFor: string;
  children: React.ReactNode;
}) {
  return (
    <div className="space-y-1.5">
      <label className="text-sm font-medium text-foreground" htmlFor={htmlFor}>
        {label}
      </label>
      {children}
    </div>
  );
}

function HowToCreateTokenPanel() {
  return (
    <aside className="space-y-4 border-t bg-muted/40 p-5 sm:p-6 lg:border-t-0 lg:border-l">
      <div className="flex items-center gap-2">
        <span className="flex h-8 w-8 items-center justify-center rounded-full bg-primary/10 text-primary">
          <KeyRound className="h-4 w-4" aria-hidden="true" />
        </span>
        <h2 className="text-base font-semibold">How to create a token</h2>
      </div>
      <ol className="list-decimal space-y-1 pl-5 text-sm text-muted-foreground">
        <li>Create a fine-grained token</li>
        <li>Select the owner and repositories</li>
        <li>Grant read permissions</li>
      </ol>
      <div className="overflow-hidden rounded-lg border border-primary/20 bg-primary/5 text-sm">
        <table className="w-full">
          <tbody>
            {PERMISSIONS.map((row) => (
              <tr
                key={row.name}
                className={
                  row.highlight
                    ? "bg-primary/15 font-semibold text-foreground"
                    : "text-muted-foreground"
                }
              >
                <td className="px-3 py-1.5">{row.name}</td>
                <td className="px-3 py-1.5 text-right">{row.access}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="space-y-1 text-xs text-muted-foreground">
        <p>
          <span className="font-medium text-foreground">Administration: Read</span> is required for
          traffic.
        </p>
        <p>Your GitHub account also needs write access to the repository.</p>
        <p>No write permission is requested for this token.</p>
        <p>
          <a
            href={TRAFFIC_DOCS_URL}
            target="_blank"
            rel="noreferrer"
            className="text-primary hover:underline"
          >
            Traffic API docs
          </a>
        </p>
      </div>
      <div className="flex flex-col gap-2">
        <a
          href={CREATE_TOKEN_URL}
          target="_blank"
          rel="noreferrer"
          className="inline-flex items-center justify-center gap-1.5 rounded-md border bg-card px-3 py-2 text-sm font-medium text-foreground hover:bg-muted"
        >
          Create token on GitHub
          <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
        </a>
        <a
          href={SETUP_GUIDE_URL}
          target="_blank"
          rel="noreferrer"
          className="inline-flex items-center gap-1 text-sm font-medium text-primary hover:underline"
        >
          Read the setup guide
          <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
        </a>
      </div>
    </aside>
  );
}

function PrivateByDefaultBanner() {
  return (
    <div className="flex gap-3 border-t bg-primary/5 px-5 py-4 sm:px-6">
      <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-primary text-primary-foreground">
        <Lock className="h-4 w-4" aria-hidden="true" />
      </span>
      <div className="min-w-0 text-sm">
        <p className="font-semibold text-foreground">Private by default</p>
        <p className="text-muted-foreground">
          Your analytics and history are private to your account. Connecting a token does not
          publish your repositories.
        </p>
      </div>
    </div>
  );
}

function SavedTokenCard({
  ownerLogin,
  credential,
  checking,
  onCheck,
  onReplace,
  onRemove,
}: {
  ownerLogin: string;
  credential: OwnerGitHubCredential;
  checking: boolean;
  onCheck: () => void;
  onReplace: () => void;
  onRemove: () => void;
}) {
  const lastCheck = credential.lastCheck;
  const status = statusCopy(lastCheck, checking);

  return (
    <div className="space-y-3">
      <Card className="space-y-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="flex min-w-0 items-start gap-3">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-primary/10 text-primary">
              <KeyRound className="h-5 w-5" aria-hidden="true" />
            </span>
            <div className="min-w-0">
              <h2 className="truncate text-lg font-semibold">{credential.name}</h2>
              {credential.description && (
                <p className="text-sm text-muted-foreground">{credential.description}</p>
              )}
            </div>
          </div>
          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              className="bg-card text-foreground hover:bg-muted"
              disabled={checking}
              onClick={onCheck}
            >
              {checking ? "Checking…" : "Check access"}
            </Button>
            <Button
              type="button"
              className="bg-card text-foreground hover:bg-muted"
              disabled={checking}
              onClick={onReplace}
            >
              Replace
            </Button>
            <Button
              type="button"
              className="bg-card text-red-600 hover:bg-red-50"
              disabled={checking}
              onClick={onRemove}
            >
              Remove
            </Button>
          </div>
        </div>

        <div className="grid gap-3 border-y py-3 text-sm sm:grid-cols-3 sm:divide-x">
          <MetaCell label="GitHub resource owner" value={ownerLogin} />
          <MetaCell label="Expires" value={formatExpires(credential.expiresAt)} />
          <MetaCell label="Last checked" value={formatLastChecked(lastCheck?.checkedAt)} />
        </div>

        <div className="space-y-2">
          <div className="flex items-start gap-2 text-sm">
            <StatusIcon tone={status.tone} />
            <p>
              <span className="font-semibold text-foreground">{status.title}</span>{" "}
              <span className="text-muted-foreground">{status.detail}</span>
            </p>
          </div>
          <p className="flex items-start gap-1.5 text-xs text-muted-foreground">
            <Lock className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden="true" />
            Secret saved. Its value cannot be viewed or copied.
          </p>
        </div>

        <PrivateByDefaultBanner />
      </Card>

      <div className="flex flex-wrap items-start justify-between gap-3 px-1 text-sm text-muted-foreground">
        <p className="flex max-w-xl items-start gap-2">
          <Info className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>
            Removing this token stops collection. Your saved history is kept. Revoke the original
            token separately in GitHub.
          </span>
        </p>
        <a
          href={SETUP_GUIDE_URL}
          target="_blank"
          rel="noreferrer"
          className="inline-flex items-center gap-1 font-medium text-primary hover:underline"
        >
          Token setup guide
          <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
        </a>
      </div>
    </div>
  );
}

function MetaCell({ label, value }: { label: string; value: string }) {
  return (
    <div className="sm:px-3 first:sm:pl-0 last:sm:pr-0">
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className="font-medium text-foreground">{value}</p>
    </div>
  );
}

function StatusIcon({ tone }: { tone: ReturnType<typeof statusCopy>["tone"] }) {
  if (tone === "checking") {
    return <span className="mt-0.5 h-4 w-4 shrink-0 animate-pulse rounded-full bg-primary/40" />;
  }
  if (tone === "success") {
    return (
      <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" aria-hidden="true" />
    );
  }
  if (tone === "error") {
    return <Info className="mt-0.5 h-4 w-4 shrink-0 text-red-600" aria-hidden="true" />;
  }
  if (tone === "warning") {
    return <Info className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" aria-hidden="true" />;
  }
  return <Info className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />;
}

function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal.aborted) {
      reject(new DOMException("Aborted", "AbortError"));
      return;
    }
    const timer = window.setTimeout(() => {
      signal.removeEventListener("abort", onAbort);
      resolve();
    }, ms);
    function onAbort() {
      window.clearTimeout(timer);
      reject(new DOMException("Aborted", "AbortError"));
    }
    signal.addEventListener("abort", onAbort, { once: true });
  });
}
