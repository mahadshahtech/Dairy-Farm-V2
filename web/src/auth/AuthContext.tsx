import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";
import {
  fetchMe,
  fetchMemberships,
  login as apiLogin,
  logout as apiLogout,
  refreshSession,
  switchFarm as apiSwitchFarm,
} from "@/api/auth";
import { ApiError } from "@/api/client";
import type {
  AuthSession,
  Farm,
  Membership,
  MembershipListItem,
  User,
} from "@/api/types";

type AuthState = {
  ready: boolean;
  user: User | null;
  farm: Farm | null;
  membership: Membership | null;
  memberships: MembershipListItem[];
  login: (identifier: string, password: string) => Promise<void>;
  logout: () => Promise<void>;
  switchFarm: (membershipId: string) => Promise<void>;
  refreshMemberships: () => Promise<void>;
  applySession: (session: AuthSession) => void;
};

const AuthContext = createContext<AuthState | null>(null);

function applySessionFields(session: {
  user: User;
  farm: Farm;
  membership: Membership;
}) {
  return {
    user: session.user,
    farm: session.farm,
    membership: session.membership,
  };
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [ready, setReady] = useState(false);
  const [user, setUser] = useState<User | null>(null);
  const [farm, setFarm] = useState<Farm | null>(null);
  const [membership, setMembership] = useState<Membership | null>(null);
  const [memberships, setMemberships] = useState<MembershipListItem[]>([]);

  const applySession = useCallback((session: AuthSession) => {
    const next = applySessionFields(session);
    setUser(next.user);
    setFarm(next.farm);
    setMembership(next.membership);
  }, []);

  const refreshMemberships = useCallback(async () => {
    const res = await fetchMemberships();
    setMemberships(res.memberships);
  }, []);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        // Prefer cookie session: try /v1/me, else refresh.
        try {
          const me = await fetchMe();
          if (cancelled) return;
          setUser(me.user);
          setFarm(me.farm);
          setMembership(me.membership);
          const list = await fetchMemberships();
          if (!cancelled) setMemberships(list.memberships);
        } catch (err) {
          if (err instanceof ApiError && err.status === 401) {
            const session = await refreshSession();
            if (cancelled) return;
            applySession(session);
            const list = await fetchMemberships();
            if (!cancelled) setMemberships(list.memberships);
          } else {
            throw err;
          }
        }
      } catch {
        if (!cancelled) {
          setUser(null);
          setFarm(null);
          setMembership(null);
          setMemberships([]);
        }
      } finally {
        if (!cancelled) setReady(true);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [applySession]);

  const login = useCallback(
    async (identifier: string, password: string) => {
      const session = await apiLogin(identifier, password);
      applySession(session);
      const list = await fetchMemberships();
      setMemberships(list.memberships);
    },
    [applySession],
  );

  const logout = useCallback(async () => {
    try {
      await apiLogout();
    } finally {
      setUser(null);
      setFarm(null);
      setMembership(null);
      setMemberships([]);
    }
  }, []);

  const switchFarm = useCallback(
    async (membershipId: string) => {
      const session = await apiSwitchFarm(membershipId);
      applySession(session);
      await refreshMemberships();
    },
    [applySession, refreshMemberships],
  );

  const value = useMemo(
    () => ({
      ready,
      user,
      farm,
      membership,
      memberships,
      login,
      logout,
      switchFarm,
      refreshMemberships,
      applySession,
    }),
    [
      ready,
      user,
      farm,
      membership,
      memberships,
      login,
      logout,
      switchFarm,
      refreshMemberships,
      applySession,
    ],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth requires AuthProvider");
  return ctx;
}
