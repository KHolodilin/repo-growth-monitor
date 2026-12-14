import logoUrl from "../assets/logo.png";

type IconProps = {
  className?: string;
};

export function LogoMark({ className }: IconProps) {
  return <img src={logoUrl} alt="" className={className} draggable={false} />;
}

export function DashboardIcon({ className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <rect
        x="3.2"
        y="3.2"
        width="7.4"
        height="7.4"
        rx="1.6"
        stroke="currentColor"
        strokeWidth="1.7"
      />
      <rect
        x="13.4"
        y="3.2"
        width="7.4"
        height="7.4"
        rx="1.6"
        stroke="currentColor"
        strokeWidth="1.7"
      />
      <rect
        x="3.2"
        y="13.4"
        width="7.4"
        height="7.4"
        rx="1.6"
        stroke="currentColor"
        strokeWidth="1.7"
      />
      <rect
        x="13.4"
        y="13.4"
        width="7.4"
        height="7.4"
        rx="1.6"
        stroke="currentColor"
        strokeWidth="1.7"
      />
    </svg>
  );
}

export function RepositoriesIcon({ className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <ellipse cx="12" cy="5.2" rx="7.6" ry="2.35" stroke="currentColor" strokeWidth="1.7" />
      <path
        d="M4.4 5.2v13.5c0 1.3 3.4 2.35 7.6 2.35s7.6-1.05 7.6-2.35V5.2"
        stroke="currentColor"
        strokeWidth="1.7"
      />
      <path
        d="M4.4 10.4c0 1.3 3.4 2.35 7.6 2.35s7.6-1.05 7.6-2.35"
        stroke="currentColor"
        strokeWidth="1.7"
      />
      <path
        d="M4.4 15.5c0 1.3 3.4 2.35 7.6 2.35s7.6-1.05 7.6-2.35"
        stroke="currentColor"
        strokeWidth="1.7"
      />
    </svg>
  );
}

export function SettingsIcon({ className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <circle cx="12" cy="12" r="3.05" stroke="currentColor" strokeWidth="1.7" />
      <path
        d="M12 3.15 13.05 5.4a1.2 1.2 0 0 0 1.62.55l2.28-.9.9 2.28a1.2 1.2 0 0 0 .55 1.62L20.85 10.7 18.6 11.75a1.2 1.2 0 0 0-.55 1.62l.9 2.28-2.28.9a1.2 1.2 0 0 0-1.62.55L12 20.85 10.95 18.6a1.2 1.2 0 0 0-1.62-.55l-2.28.9-.9-2.28a1.2 1.2 0 0 0-.55-1.62L3.15 13.3 5.4 12.25a1.2 1.2 0 0 0 .55-1.62l-.9-2.28 2.28-.9a1.2 1.2 0 0 0 1.62-.55L12 3.15Z"
        stroke="currentColor"
        strokeWidth="1.7"
        strokeLinejoin="round"
      />
    </svg>
  );
}

export function SignInIcon({ className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <circle cx="12" cy="12" r="8.4" stroke="currentColor" strokeWidth="1.7" />
      <circle cx="12" cy="9.4" r="2.35" stroke="currentColor" strokeWidth="1.7" />
      <path
        d="M7.4 17.2c1.15-2.05 2.85-3.1 4.6-3.1s3.45 1.05 4.6 3.1"
        stroke="currentColor"
        strokeWidth="1.7"
        strokeLinecap="round"
      />
    </svg>
  );
}

/** Thin-line GitHub mark for account-menu "GitHub access" (lucide has no Octocat). */
export function GitHubMarkIcon({ className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden="true">
      <path d="M12 2C6.475 2 2 6.588 2 12.253c0 4.537 2.862 8.369 6.838 9.725.5.095.687-.223.687-.493 0-.243-.009-.888-.014-1.743-2.782.62-3.369-1.38-3.369-1.38-.454-1.186-1.11-1.501-1.11-1.501-.908-.638.069-.625.069-.625 1.004.072 1.532 1.06 1.532 1.06.892 1.57 2.341 1.116 2.91.854.092-.666.35-1.117.636-1.374-2.221-.26-4.555-1.143-4.555-5.086 0-1.124.39-2.043 1.029-2.764-.103-.26-.446-1.309.098-2.728 0 0 .84-.276 2.75 1.055A9.28 9.28 0 0 1 12 6.91a9.29 9.29 0 0 1 2.504.346c1.909-1.331 2.747-1.055 2.747-1.055.546 1.419.203 2.468.1 2.728.64.721 1.028 1.64 1.028 2.764 0 3.952-2.337 4.823-4.566 5.078.359.318.679.945.679 1.904 0 1.374-.012 2.482-.012 2.82 0 .272.184.593.69.492C19.141 20.617 22 16.787 22 12.253 22 6.588 17.523 2 12 2Z" />
    </svg>
  );
}
