import { useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { useAuth } from "../lib/AuthContext";
import {
  listAdminOwners,
  loginUrlWithContinue,
  ownersWithGitHubAccess,
} from "../lib/ownerGitHubAccessApi";

/**
 * Gate for owner-scoped admin pages (repos, badges, GitHub access): authenticated +
 * canManageGitHubAccess for this owner. Global ADMIN alone is not enough.
 */
export function OwnerAdminGate({ children }: { children: React.ReactNode }) {
  const { owner: ownerParam = "" } = useParams<{ owner: string }>();
  const { me, loading } = useAuth();
  const ownerLogin = ownerParam.trim();
  const needsAsyncCheck = !loading && me.authenticated && Boolean(ownerLogin);
  const [asyncStatus, setAsyncStatus] = useState<"loading" | "ok" | "denied">("loading");

  useEffect(() => {
    if (!needsAsyncCheck) {
      return;
    }
    let cancelled = false;
    void Promise.resolve().then(() => {
      if (cancelled) return;
      setAsyncStatus("loading");
      void listAdminOwners()
        .then((owners) => {
          /* v8 ignore next */
          if (cancelled) return;
          const allowed = ownersWithGitHubAccess(owners).some(
            (row) => row.login.toLowerCase() === ownerLogin.toLowerCase(),
          );
          setAsyncStatus(allowed ? "ok" : "denied");
        })
        .catch(() => {
          /* v8 ignore next */
          if (cancelled) return;
          setAsyncStatus("denied");
        });
    });
    return () => {
      cancelled = true;
    };
  }, [needsAsyncCheck, me.userId, ownerLogin]);

  const status = needsAsyncCheck ? asyncStatus : loading ? "loading" : "denied";

  if (loading || (me.authenticated && status === "loading")) {
    return <p role="status">Checking access…</p>;
  }
  if (!me.authenticated) {
    const continueTo = ownerLogin
      ? `/admin/owners/${encodeURIComponent(ownerLogin)}/github-access`
      : "/admin/github-access";
    const href = loginUrlWithContinue(me.loginUrl || "/login", continueTo);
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
  if (status === "denied") {
    return (
      <section role="alert">
        <h1>GitHub access unavailable</h1>
        <p>You cannot manage GitHub access for this owner.</p>
      </section>
    );
  }
  return children;
}
