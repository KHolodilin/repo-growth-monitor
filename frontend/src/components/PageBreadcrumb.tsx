import { Link } from "react-router-dom";
import type { Repository } from "../lib/api";
import type { AdminOwner } from "../lib/ownerGitHubAccessApi";
import { OwnerSwitcher } from "./OwnerSwitcher";
import { RepoSwitcher } from "./RepoSwitcher";

export type BreadcrumbItem = {
  label: string;
  to?: string;
  repoSwitcher?: {
    currentId: number;
    hrefFor: (repository: Repository) => string;
    description?: string;
  };
  /** Same Switch owner control as Repositories; only attach when owners.length >= 2. */
  ownerSwitcher?: {
    owners: AdminOwner[];
    currentLogin: string;
    hrefFor: (owner: AdminOwner) => string;
  };
};

export function PageBreadcrumb({ items }: { items: BreadcrumbItem[] }) {
  return (
    <nav
      className="flex min-w-0 flex-wrap items-center gap-y-1 text-sm md:block"
      aria-label="Breadcrumb"
    >
      {items.map((item, index) => (
        <span
          key={`${item.label}-${index}`}
          className="inline-flex min-w-0 max-w-full items-center md:inline"
        >
          {index > 0 && (
            <span className="mx-2 shrink-0 text-muted-foreground" aria-hidden="true">
              ›
            </span>
          )}
          {item.ownerSwitcher ? (
            <OwnerSwitcher
              owners={item.ownerSwitcher.owners}
              currentLogin={item.ownerSwitcher.currentLogin}
              hrefFor={item.ownerSwitcher.hrefFor}
            />
          ) : item.repoSwitcher ? (
            <RepoSwitcher
              currentId={item.repoSwitcher.currentId}
              currentLabel={item.label}
              hrefFor={item.repoSwitcher.hrefFor}
              description={item.repoSwitcher.description}
            />
          ) : item.to ? (
            <Link className="font-medium text-muted-foreground hover:text-foreground" to={item.to}>
              {item.label}
            </Link>
          ) : index === items.length - 1 ? (
            <h1 className="inline min-w-0 break-normal text-sm font-medium text-muted-foreground">
              {item.label}
            </h1>
          ) : (
            <span className="inline min-w-0 break-normal text-sm font-medium text-muted-foreground">
              {item.label}
            </span>
          )}
        </span>
      ))}
    </nav>
  );
}
