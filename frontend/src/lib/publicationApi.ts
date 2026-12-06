import { api } from "./api";

export type PublicationPolicy = {
  dashboard: boolean;
  traffic: boolean;
  stats: boolean;
  search: boolean;
  topics: boolean;
  growthEvents: boolean;
};

export type PublicationBlockReason =
  | "RESERVED_PUBLIC_NAMESPACE"
  | "VISIBILITY_NOT_PUBLIC"
  | "VISIBILITY_NOT_VERIFIED"
  | "VISIBILITY_VERIFICATION_EXPIRED"
  | "VISIBILITY_VERIFICATION_IN_FUTURE";

export type PublicationAdminView = {
  repositoryId: number;
  ownerId: number;
  canonicalPath: string;
  revision: number;
  configured: PublicationPolicy;
  effective: PublicationPolicy;
  visibility: string;
  visibilityVerifiedAt: string | null;
  publishable: boolean;
  blockReasons: PublicationBlockReason[];
  allowedActions: ("PREVIEW_IMPACT" | "UPDATE")[];
};

export type AffectedBadge = {
  id: number;
  publicId: string;
  name: string;
  type: string;
  version: number;
  reasons: string[];
};

export type PublicationImpact = {
  proposed: PublicationPolicy;
  revision: number;
  affectedBadges: AffectedBadge[];
  fingerprint: string;
};

export type PublicationApplyResult = {
  publication: PublicationAdminView;
  unpublishedBadges: AffectedBadge[];
};

export function getRepositoryPublication(repositoryId: number) {
  return api<PublicationAdminView>(`/api/v1/admin/repositories/${repositoryId}/publication`);
}

export function previewRepositoryPublication(
  repositoryId: number,
  configured: PublicationPolicy,
  expectedRevision: number,
) {
  return api<PublicationImpact>(`/api/v1/admin/repositories/${repositoryId}/publication/impact`, {
    method: "POST",
    body: JSON.stringify({ configured, expectedRevision }),
  });
}

export function saveRepositoryPublication(
  repositoryId: number,
  configured: PublicationPolicy,
  expectedRevision: number,
  impact: PublicationImpact,
) {
  return api<PublicationApplyResult>(`/api/v1/admin/repositories/${repositoryId}/publication`, {
    method: "POST",
    headers: { "X-Request-ID": requestId() },
    body: JSON.stringify({
      configured,
      expectedRevision,
      impactFingerprint: impact.fingerprint,
      confirmedBadges: impact.affectedBadges.map(({ id, version }) => ({ id, version })),
    }),
  });
}

export function samePublicationPolicy(
  left: PublicationPolicy | null | undefined,
  right: PublicationPolicy | null | undefined,
) {
  return (
    left != null &&
    right != null &&
    left.dashboard === right.dashboard &&
    left.traffic === right.traffic &&
    left.stats === right.stats &&
    left.search === right.search &&
    left.topics === right.topics &&
    left.growthEvents === right.growthEvents
  );
}

function requestId() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `publication-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}
