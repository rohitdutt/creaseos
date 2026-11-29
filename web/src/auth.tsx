import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { api, authGet, loadTokens, saveTokens } from "./api";
import type { Me, TokenPair } from "./types";

interface AuthState {
  me: Me | null;
  loading: boolean;
  login: (identifier: string, password: string) => Promise<void>;
  logout: () => void;
}

const Ctx = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me | null>(null);
  const [loading, setLoading] = useState<boolean>(() => loadTokens() !== null);

  useEffect(() => {
    if (!loadTokens()) return;
    authGet<Me>("/auth/me")
      .then(setMe)
      .catch(() => saveTokens(null))
      .finally(() => setLoading(false));
  }, []);

  const login = useCallback(async (identifier: string, password: string) => {
    const t = await api<TokenPair>("/auth/login", { method: "POST", body: JSON.stringify({ identifier, password }) });
    saveTokens(t);
    setMe(await authGet<Me>("/auth/me"));
  }, []);

  const logout = useCallback(() => {
    saveTokens(null);
    setMe(null);
  }, []);

  const value = useMemo(() => ({ me, loading, login, logout }), [me, loading, login, logout]);
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}

export function useAuth(): AuthState {
  const v = useContext(Ctx);
  if (!v) throw new Error("useAuth outside AuthProvider");
  return v;
}
