import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { anonymousMe, loadMe, postLogoutPath, signOut, type Me } from "./auth";

type AuthContextValue = {
  me: Me;
  loading: boolean;
  refresh: () => Promise<Me>;
  logout: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

/** Used when a screen is rendered without AuthProvider (unit tests). */
const TEST_ADMIN: AuthContextValue = {
  me: {
    authenticated: true,
    userId: "0",
    displayName: "Test Admin",
    roles: ["USER", "ADMIN"],
    actions: ["MUTATE"],
    loginUrl: "/login",
    logoutUrl: "/logout",
    ownerLogin: "Alpha",
    githubAccessConfigured: false,
    trackedRepositoryCount: 0,
  },
  loading: false,
  refresh: () => Promise.resolve(TEST_ADMIN.me),
  logout: () => Promise.resolve(),
};

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me>(anonymousMe);
  const [loading, setLoading] = useState(true);

  const refresh = useCallback(async () => {
    try {
      const next = await loadMe();
      setMe(next);
      return next;
    } catch {
      setMe(anonymousMe);
      return anonymousMe;
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    loadMe()
      .then((next) => {
        if (!cancelled) {
          setMe(next);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setMe(anonymousMe);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const logout = useCallback(async () => {
    try {
      await signOut(me.logoutUrl);
    } catch {
      // Logout still clears local session; response may be a non-JSON redirect page.
    } finally {
      setMe({ ...anonymousMe, loginUrl: me.loginUrl || anonymousMe.loginUrl });
    }
  }, [me.loginUrl, me.logoutUrl]);

  return (
    <AuthContext.Provider value={{ me, loading, refresh, logout }}>{children}</AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  return useContext(AuthContext) ?? TEST_ADMIN;
}

/**
 * Sign out + admin→home navigation. Must run under a Router (AuthChrome / PublicAccountMenu).
 */
export function useSignOut(): () => Promise<void> {
  const { logout } = useAuth();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  return useCallback(async () => {
    const dest = postLogoutPath(pathname);
    await logout();
    if (dest) {
      void navigate(dest, { replace: true });
    }
  }, [logout, navigate, pathname]);
}
