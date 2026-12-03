import { useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { useAuth } from "../lib/AuthContext";
import {
  listAdminOwners,
  loginUrlWithContinue,
  ownersWithGitHubAccess,
} from "../lib/ownerGitHubAccessApi";

/**
 * Gate for owner-scoped GitHub access: authenticated + canManageGitHubAccess for this owner.
 * Global ADMIN alone is not enough.
 */
export function OwnerAdminGate({ children }: { children: React.ReactNode }) {
  const { owner: ownerParam = "" } = useParams<{ owner: string }>();
  const { me, loading } = useAuth();
  const ownerLogin = ownerParam.trim();
  const [status, setStatus] = useState<"loading" | "ok" | "denied">("loading");

  useEffect(() => {
    if (loading) {
      return;
    }
    if (!me.authenticated || !ownerLogin) {
      setStatus("denied");
      return;
    }
    let cancelled = false;
    setStatus("loading");
    void listAdminOwners()
      .then((owners) => {
        /* v8 ignore next */
        if (cancelled) return;
        const allowed = ownersWithGitHubAccess(owners).some(
          (row) => row.login.toLowerCase() === ownerLogin.toLowerCase(),
        );
        setStatus(allowed ? "ok" : "denied");
      })
      .catch(() => {
        /* v8 ignore next */
        if (cancelled) return;
        setStatus("denied");
      });
    return () => {
      cancelled = true;
    };
  }, [loading, me.authenticated, me.userId, ownerLogin]);

  if (loading || (me.authenticated && status === "loading")) {
    return <p role="status">Checking access…</p>;
  }
  if (!me.authenticated) {
    const path = `/admin/owners/${encodeURIComponent(ownerLogin)}/github-access`;
    const href = loginUrlWithContinue(me.loginUrl, path);
    return (
      <section role="alert">
        <h1>Sign in required</h1>
        <a href={href}>Sign in</a>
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
