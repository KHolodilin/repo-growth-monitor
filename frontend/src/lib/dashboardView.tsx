import { createContext, useContext, type ReactNode } from "react";
import { repoPathFromFullName } from "./repoPaths";
export type DashboardViewOptions = {
  public?: boolean;
  /** When false, charts skip expected T−1 collection warnings (empty/paused public archives). */
  collectionExpected?: boolean;
  scopeKey?: string;
  heading?: string;
  headerLeading?: ReactNode;
  repositoryHref?: (id: number | string) => string;
  showRepositories?: boolean;
  trafficEnabled?: boolean;
  statsEnabled?: boolean;
  /** Owner-scoped pages: show repo name only (no owner/ prefix). Multi-owner lists keep fullName. */
  omitOwnerPrefix?: boolean;
};
export const DashboardViewContext = createContext<DashboardViewOptions>({});
export const useDashboardView = () => useContext(DashboardViewContext);
export function repositoryHref(
  view: DashboardViewOptions,
  id: number | string,
  fullName?: string | null,
) {
  if (view.repositoryHref) {
    return view.repositoryHref(id);
  }
  if (fullName) {
    return repoPathFromFullName(fullName);
  }
  return "/";
}
/** Display label for a repository; strips owner/ on owner-scoped dashboards. */
export function repositoryLabel(
  fullName: string | null | undefined,
  view: Pick<DashboardViewOptions, "omitOwnerPrefix"> = {},
): string {
  if (!fullName) {
    return "";
  }
  if (!view.omitOwnerPrefix) {
    return fullName;
  }
  const slash = fullName.indexOf("/");
  return slash >= 0 ? fullName.slice(slash + 1) : fullName;
}
