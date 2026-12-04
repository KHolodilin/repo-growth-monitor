import {
  useEffect,
  useId,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent as ReactKeyboardEvent,
} from "react";
import { useNavigate } from "react-router-dom";
import { Building2, Check, ChevronDown, Search, User } from "lucide-react";
import { useIsMobileChart } from "../lib/useMediaQuery";
import type { AdminOwner } from "../lib/ownerGitHubAccessApi";
import { cn } from "../lib/utils";

type OwnerSwitcherProps = {
  owners: AdminOwner[];
  currentLogin: string;
  hrefFor: (owner: AdminOwner) => string;
};

/** Same chrome as RepoSwitcher: title, search, scrollable list, checkmark on current. */
export function OwnerSwitcher({ owners, currentLogin, hrefFor }: OwnerSwitcherProps) {
  const navigate = useNavigate();
  const mobile = useIsMobileChart();
  const [menuPosition, setMenuPosition] = useState({ left: 16, top: 0, width: 280 });
  const rootRef = useRef<HTMLSpanElement>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const highlightedRef = useRef<HTMLButtonElement | null>(null);
  const tipId = useId();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [highlighted, setHighlighted] = useState(0);

  const currentLabel = currentLogin.trim() || "Owner";

  const options = useMemo(() => {
    const sorted = [...owners].sort((left, right) =>
      left.login.localeCompare(right.login, undefined, { sensitivity: "base" }),
    );
    const needle = query.trim().toLowerCase();
    if (!needle) {
      return sorted;
    }
    return sorted.filter((owner) => owner.login.toLowerCase().includes(needle));
  }, [owners, query]);

  useLayoutEffect(() => {
    if (!open || !mobile) return;
    const update = () => {
      const rect = rootRef.current!.getBoundingClientRect();
      const width = Math.min(352, document.documentElement.clientWidth - 32);
      setMenuPosition({
        left: Math.max(16, Math.min(rect.left, document.documentElement.clientWidth - width - 16)),
        top: rect.bottom + 4,
        width,
      });
    };
    update();
    window.addEventListener("resize", update);
    window.addEventListener("scroll", update, true);
    return () => {
      window.removeEventListener("resize", update);
      window.removeEventListener("scroll", update, true);
    };
  }, [open, mobile]);

  useEffect(() => {
    if (!open) {
      return;
    }
    searchRef.current?.focus();
    function onPointerDown(event: MouseEvent) {
      if (rootRef.current && !rootRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    }
    function onKeyDown(event: globalThis.KeyboardEvent) {
      if (event.key === "Escape") {
        setOpen(false);
      }
    }
    document.addEventListener("mousedown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  const highlightKey = open
    ? `${query}\0${currentLogin}\0${options.map((owner) => owner.id).join(",")}`
    : "closed";
  const [seenHighlightKey, setSeenHighlightKey] = useState(highlightKey);
  if (open && highlightKey !== seenHighlightKey) {
    setSeenHighlightKey(highlightKey);
    if (query.trim()) {
      setHighlighted(0);
    } else {
      const index = options.findIndex(
        (owner) => owner.login.toLowerCase() === currentLogin.toLowerCase(),
      );
      setHighlighted(index >= 0 ? index : 0);
    }
  } else if (!open && seenHighlightKey !== "closed") {
    setSeenHighlightKey("closed");
  }

  useEffect(() => {
    highlightedRef.current?.scrollIntoView({ block: "nearest" });
  }, [highlighted]);

  function select(owner: AdminOwner) {
    setOpen(false);
    const to = hrefFor(owner);
    void navigate(to, { replace: false });
  }

  function onSearchKeyDown(event: ReactKeyboardEvent<HTMLInputElement>) {
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setHighlighted((index) => Math.min(index + 1, Math.max(options.length - 1, 0)));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setHighlighted((index) => Math.max(index - 1, 0));
    } else if (event.key === "Enter") {
      event.preventDefault();
      const owner = options[highlighted];
      if (owner) {
        select(owner);
      }
    }
  }

  // Always expose Switch owner chrome when there is at least one manageable owner
  // (including a single-item list) — same affordance as Switch repository.
  if (owners.length === 0) {
    return (
      <span className="inline-flex min-w-0 max-w-full items-center font-medium text-muted-foreground">
        <span className="min-w-0 truncate" title={currentLabel}>
          {currentLabel}
        </span>
      </span>
    );
  }

  return (
    <span ref={rootRef} className="relative inline-block min-w-0 max-w-full align-bottom">
      <button
        type="button"
        className="group relative inline-flex max-w-full items-center gap-1 font-medium text-muted-foreground hover:text-foreground"
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-label="Switch owner"
        aria-describedby={!open ? tipId : undefined}
        onClick={() => {
          if (open) {
            setOpen(false);
            return;
          }
          setQuery("");
          setOpen(true);
        }}
      >
        <span
          className="min-w-0 truncate text-left md:whitespace-normal md:break-all"
          title={currentLabel}
        >
          {currentLabel}
        </span>
        <ChevronDown className="h-3.5 w-3.5 shrink-0 opacity-70" aria-hidden="true" />
      </button>
      {open && (
        <div
          style={mobile ? menuPosition : undefined}
          className="fixed z-50 mt-1 w-[min(22rem,calc(100vw-2.5rem))] overflow-hidden rounded-xl border bg-card shadow-lg md:absolute md:left-0"
        >
          <div className="border-b px-3 py-2 text-sm font-medium">Switch owner</div>
          <div className="relative border-b px-2 py-2">
            <Search className="pointer-events-none absolute left-4 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
            <input
              ref={searchRef}
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={onSearchKeyDown}
              aria-label="Search owners"
              placeholder="Search owners"
              className="w-full rounded-md border bg-background py-1.5 pl-8 pr-3 text-sm outline-hidden focus:border-primary"
            />
          </div>
          <div className="max-h-72 overflow-y-auto py-1" role="listbox">
            {options.length === 0 && (
              <p className="px-3 py-2 text-sm text-muted-foreground">No owners found</p>
            )}
            {options.map((owner, index) => {
              const current = owner.login.toLowerCase() === currentLogin.toLowerCase();
              const org = owner.type.toUpperCase() === "ORGANIZATION";
              return (
                <button
                  key={owner.id}
                  ref={index === highlighted ? highlightedRef : undefined}
                  type="button"
                  role="option"
                  aria-selected={current}
                  className={cn(
                    "flex w-full items-center gap-2 border-l-2 px-3 py-1.5 text-left text-sm",
                    index === highlighted ? "border-primary bg-muted" : "border-transparent",
                  )}
                  onMouseEnter={() => setHighlighted(index)}
                  onClick={() => select(owner)}
                >
                  <span className="flex w-4 shrink-0 justify-center">
                    {current ? <Check className="h-3.5 w-3.5" aria-hidden="true" /> : null}
                  </span>
                  {org ? (
                    <Building2
                      className="h-3.5 w-3.5 shrink-0 text-muted-foreground"
                      aria-hidden="true"
                    />
                  ) : (
                    <User
                      className="h-3.5 w-3.5 shrink-0 text-muted-foreground"
                      aria-hidden="true"
                    />
                  )}
                  <span className="min-w-0 truncate">{owner.login}</span>
                </button>
              );
            })}
          </div>
        </div>
      )}
    </span>
  );
}
