import { GitHubMarkIcon } from "./icons";

/** Logged-out header CTA: white pill with GitHub mark + label (matches onboarding desired chrome). */
export function SignInWithGitHubLink({ href }: { href: string }) {
  return (
    <a
      href={href}
      className="inline-flex h-9 shrink-0 items-center gap-2 rounded-full border border-slate-200 bg-white px-3.5 text-sm font-medium text-slate-900 shadow-sm hover:bg-slate-50"
    >
      <GitHubMarkIcon className="h-4 w-4 shrink-0 text-slate-900" />
      Sign in with GitHub
    </a>
  );
}
