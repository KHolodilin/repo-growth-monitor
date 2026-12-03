import { useEffect, useState } from "react";
import { Navigate, Route, Routes, useParams } from "react-router-dom";
import { Layout } from "./components/Layout";
import { DashboardPage } from "./pages/DashboardPage";
import { RepositoriesPage } from "./pages/RepositoriesPage";
import { RepositoryDetailsPage } from "./pages/RepositoryDetailsPage";
import { QueryDetailsPage } from "./pages/QueryDetailsPage";
import { CompetitorCardPage } from "./pages/CompetitorCardPage";
import { TopicDetailsPage } from "./pages/TopicDetailsPage";
import { TopicCompetitorCardPage } from "./pages/TopicCompetitorCardPage";
import { SearchResultsPage } from "./pages/SearchResultsPage";
import { TrafficHistoryPage } from "./pages/TrafficHistoryPage";
import { BadgesPage } from "./pages/BadgesPage";
import { GitHubAccessEntryPage, GitHubAccessPage } from "./pages/GitHubAccessPage";
import { AuthProvider, useAuth } from "./lib/AuthContext";
import {
  listAdminOwners,
  loginUrlWithContinue,
  ownersWithGitHubAccess,
} from "./lib/ownerGitHubAccessApi";
import { PublicLayout, PublicNotFound } from "./public/PublicLayout";
import { PublicHomePage } from "./public/PublicHomePage";
import { PublicScopePage } from "./public/PublicScopePage";

/** Bare /admin/badges|repositories without owner are bugs — send admins to their owner. */
function AdminOwnerRedirect({ section }: { section: "badges" | "repositories" }) {
  const { me, loading } = useAuth();
  if (loading) {
    return <p role="status">Checking access…</p>;
  }
  if (!me.authenticated || !me.roles.includes("ADMIN")) {
    return (
      <section role="alert">
        <h1>Admin access required</h1>
        <a href={me.loginUrl}>Sign in</a>
      </section>
    );
  }
  if (!me.ownerLogin) {
    return (
      <section role="alert">
        <h1>Admin owner is not configured</h1>
        <p>Track repositories for your GitHub owner, then reopen this page.</p>
      </section>
    );
  }
  return <Navigate to={`/admin/owners/${encodeURIComponent(me.ownerLogin)}/${section}`} replace />;
}

function Shell() {
  const { me, loading } = useAuth();
  if (loading) {
    return <p role="status">Checking access…</p>;
  }
  if (me.authenticated && me.roles.includes("ADMIN")) {
    return <Layout />;
  }
  return <PublicLayout />;
}

function AdminOnly({ children }: { children: React.ReactNode }) {
  const { me, loading } = useAuth();
  if (loading) {
    return <p role="status">Checking access…</p>;
  }
  if (!me.authenticated || !me.roles.includes("ADMIN")) {
    return (
      <section role="alert">
        <h1>Admin access required</h1>
        <a href={me.loginUrl}>Sign in</a>
      </section>
    );
  }
  return children;
}

/**
 * Gate for owner-scoped GitHub access: authenticated + canManageGitHubAccess for this owner.
 * Global ADMIN alone is not enough.
 */
function OwnerAdminGate({ children }: { children: React.ReactNode }) {
  const { owner: ownerParam = "" } = useParams<{ owner: string }>();
  const { me, loading } = useAuth();
  const ownerLogin = ownerParam.trim();
  const [status, setStatus] = useState<"loading" | "ok" | "denied">("loading");

  useEffect(() => {
    if (loading) {
      return;
    }
    if (!me.authenticated) {
      setStatus("denied");
      return;
    }
    if (!ownerLogin) {
      setStatus("denied");
      return;
    }
    let cancelled = false;
    setStatus("loading");
    void listAdminOwners()
      .then((owners) => {
        if (cancelled) {
          return;
        }
        const allowed = ownersWithGitHubAccess(owners).some(
          (row) => row.login.toLowerCase() === ownerLogin.toLowerCase(),
        );
        setStatus(allowed ? "ok" : "denied");
      })
      .catch(() => {
        if (!cancelled) {
          // Global ADMIN without owner-admin assignment is not enough.
          setStatus("denied");
        }
      });
    return () => {
      cancelled = true;
    };
  }, [loading, me.authenticated, me.userId, ownerLogin]);

  if (loading || status === "loading") {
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

/**
 * Landing is always the published owners directory (issue #221).
 * Admin all-repo Portfolio is not the home entry — owner scope lives at /:owner.
 */
function HomePage() {
  const { loading } = useAuth();
  if (loading) {
    return <p role="status">Checking access…</p>;
  }
  return <PublicHomePage />;
}

/** Admin Portfolio (Disc./Activity) like main; anonymous keeps the public owner dashboard. */
function OwnerPortfolioPage() {
  const { me, loading } = useAuth();
  if (loading) {
    return <p role="status">Checking access…</p>;
  }
  if (me.authenticated && me.roles.includes("ADMIN")) {
    return <DashboardPage />;
  }
  return <PublicScopePage />;
}

export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route element={<Shell />}>
          <Route path="/" element={<HomePage />} />
          <Route
            path="/admin/repositories"
            element={<AdminOwnerRedirect section="repositories" />}
          />
          <Route path="/admin/badges" element={<AdminOwnerRedirect section="badges" />} />
          <Route path="/admin/github-access" element={<GitHubAccessEntryPage />} />
          <Route
            path="/admin/owners/:owner/repositories"
            element={
              <AdminOnly>
                <RepositoriesPage />
              </AdminOnly>
            }
          />
          <Route
            path="/admin/owners/:owner/badges"
            element={
              <AdminOnly>
                <BadgesPage />
              </AdminOnly>
            }
          />
          <Route
            path="/admin/owners/:owner/github-access"
            element={
              <OwnerAdminGate>
                <GitHubAccessPage />
              </OwnerAdminGate>
            }
          />
          <Route path="/admin" element={<AdminOwnerRedirect section="repositories" />} />
          <Route
            path="/admin/search-runs/:id"
            element={
              <AdminOnly>
                <SearchResultsPage />
              </AdminOnly>
            }
          />
          <Route path="/:owner" element={<OwnerPortfolioPage />} />
          <Route path="/:owner/:repository" element={<RepositoryDetailsPage />} />
          <Route path="/:owner/:repository/traffic/history" element={<TrafficHistoryPage />} />
          <Route
            path="/:owner/:repository/search-queries/:queryId"
            element={<QueryDetailsPage />}
          />
          <Route
            path="/:owner/:repository/search-queries/:queryId/competitors/:githubRepositoryId"
            element={<CompetitorCardPage />}
          />
          <Route path="/:owner/:repository/topics/:topic" element={<TopicDetailsPage />} />
          <Route
            path="/:owner/:repository/topics/:topic/competitors/:githubRepositoryId"
            element={<TopicCompetitorCardPage />}
          />
          <Route path="*" element={<PublicNotFound />} />
        </Route>
      </Routes>
    </AuthProvider>
  );
}
