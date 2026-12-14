import type { OwnerGitHubAccessConnection, OwnerGitHubCheck } from "./ownerGitHubAccessApi";
import { isCheckInProgress } from "./ownerGitHubAccessApi";

export type CheckStatusCopy = {
  title: string;
  detail: string;
  tone: "success" | "error" | "warning" | "muted" | "checking";
};

export function statusCopy(
  lastCheck: OwnerGitHubCheck | null | undefined,
  checking: boolean,
): CheckStatusCopy {
  if (checking || (lastCheck && isCheckInProgress(lastCheck.state))) {
    return {
      title: "Checking access…",
      detail: "Waiting for the Collector to verify this token.",
      tone: "checking",
    };
  }
  if (!lastCheck) {
    return {
      title: "Not checked.",
      detail: "Run Check access to verify this token.",
      tone: "muted",
    };
  }
  const state = lastCheck.state.toUpperCase();
  const summary = lastCheck.summary?.trim();
  if (state === "SUCCEEDED" || state === "SUCCESS" || state === "OK") {
    return {
      title: "Last check successful.",
      detail: summary || "GitHub accepted the token. Access checks completed.",
      tone: "success",
    };
  }
  if (state === "TOKEN_REJECTED" || state === "REJECTED") {
    return {
      title: "Token rejected.",
      detail: summary || "GitHub did not accept this token.",
      tone: "error",
    };
  }
  if (state === "PARTIAL_ACCESS") {
    return {
      title: "Partial access.",
      detail: summary || "Some repositories could not be checked for traffic.",
      tone: "warning",
    };
  }
  if (state === "RATE_LIMITED") {
    return {
      title: "GitHub rate limit.",
      detail: summary || "Try again after the rate limit resets.",
      tone: "warning",
    };
  }
  if (state === "UNAVAILABLE") {
    return {
      title: "Check temporarily unavailable.",
      detail: summary || "The Collector could not complete this check.",
      tone: "warning",
    };
  }
  if (state === "FAILED") {
    return {
      title: "Last check failed.",
      detail: summary || "The access check did not succeed.",
      tone: "error",
    };
  }
  if (state === "NOT_CHECKED") {
    return {
      title: "Not checked.",
      detail: summary || "Token accepted. Traffic access has not been checked yet.",
      tone: "muted",
    };
  }
  return {
    title: "Last check result.",
    detail: summary || state,
    tone: "muted",
  };
}

export function formatExpires(iso: string | null | undefined, now = Date.now()): string {
  if (!iso) {
    return "Not available";
  }
  const then = new Date(iso).getTime();
  if (Number.isNaN(then)) {
    return "Not available";
  }
  const ms = then - now;
  if (ms < 0) {
    return "Expired";
  }
  const days = Math.floor(ms / 86_400_000);
  if (days === 0) {
    return "Today";
  }
  if (days === 1) {
    return "In 1 day";
  }
  return `In ${days} days`;
}

export function formatLastChecked(iso: string | null | undefined, now = Date.now()): string {
  if (!iso) {
    return "Not checked";
  }
  const then = new Date(iso).getTime();
  if (Number.isNaN(then)) {
    return "Not checked";
  }
  const seconds = Math.max(0, Math.floor((now - then) / 1000));
  if (seconds < 60) {
    return "Just now";
  }
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) {
    return minutes === 1 ? "1 minute ago" : `${minutes} minutes ago`;
  }
  const hours = Math.floor(minutes / 60);
  if (hours < 24) {
    return hours === 1 ? "1 hour ago" : `${hours} hours ago`;
  }
  const days = Math.floor(hours / 24);
  return days === 1 ? "1 day ago" : `${days} days ago`;
}

export function mergeCheckIntoConnection(
  prev: OwnerGitHubAccessConnection | null,
  check: OwnerGitHubCheck,
): OwnerGitHubAccessConnection | null {
  if (!prev?.credential) {
    return prev;
  }
  if (
    check.credentialVersion &&
    prev.credential.version &&
    check.credentialVersion !== prev.credential.version
  ) {
    return prev;
  }
  return {
    ...prev,
    credential: {
      ...prev.credential,
      lastCheck: check,
    },
  };
}
