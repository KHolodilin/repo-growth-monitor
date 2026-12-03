import { Navigate, Route, Routes } from "react-router-dom";
import { Layout } from "./components/Layout";
import { OwnerAdminGate } from "./components/OwnerAdminGate";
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
import { PublicLayout, PublicNotFound } from "./public/PublicLayout";
import { PublicHomePage } from "./public/PublicHomePage";
import { PublicScopePage } from "./public/PublicScopePage";

/** Bare /admin/badges|repositories without owner — send signed-in users to their owner scope. */
function AdminOwnerRedirect({ section }: { section: "badges" | "repositories" }) {
  const { me } = useAuth();
  // Shell already waits for auth; guests never reach Layout admin routes authenticated.
  if (!me.authenticated) {
    return (
      <section role="alert" className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">Sign in required</h1>
        <a href={me.loginUrl || "/login"} className="text-primary underline">
          Sign in
        </a>
      </section>
    );
  }
  if (me.ownerLogin) {
    return (
      <Navigate to={`/admin/owners/${encodeURIComponent(me.ownerLogin)}/${section}`} replace />
    );
  }
  // Owner-admins without me.ownerLogin land on GitHub access to pick/connect an owner.
  return <Navigate to="/admin/github-access" replace />;
}

function Shell() {
  const { me, loading } = useAuth();
  if (loading) {
    return <p role="status">Checking access…</p>;
  }
  // Any signed-in session gets the account chrome (Repositories / GitHub access / …).
  if (me.authenticated) {
    return <Layout />;
  }
  return <PublicLayout />;
}

/**
 * Authenticated shell for owner-scoped admin pages. Missing/invalid tokens surface as in-page
 * CTAs inside the page (or below) — never a second login wall for an already signed-in session.
 */
function AdminOnly({ children }: { children: React.ReactNode }) {
  const { me } = useAuth();
  if (!me.authenticated) {
    return (
      <section role="alert" className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">Sign in required</h1>
        <a href={me.loginUrl || "/login"} className="text-primary underline">
          Sign in
        </a>
      </section>
    );
  }
  if (!me.roles.includes("ADMIN")) {
    // Owner-admins without global ADMIN still see the page chrome + in-page token CTA.
    return (
      <section role="alert" className="space-y-3 py-8">
        <h1 className="text-2xl font-semibold">Connect a GitHub token</h1>
        <p className="text-sm text-muted-foreground">
          This page needs a connected owner token. Open GitHub access to add one — you stay signed
          in.
        </p>
        <a href="/admin/github-access" className="inline-flex text-primary underline">
          GitHub access
        </a>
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
  return <PublicHomePage />;
}

/** Admin Portfolio (Disc./Activity) like main; anonymous keeps the public owner dashboard. */
function OwnerPortfolioPage() {
  const { me } = useAuth();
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
