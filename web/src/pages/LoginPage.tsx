import { useState } from "react";
import { Navigate, useNavigate } from "react-router-dom";
import { useAuth } from "@/auth/AuthContext";
import { ApiError } from "@/api/client";
import { Button } from "@/components/ui/Button";
import { FieldError, Input, Label } from "@/components/ui/Input";
import { ConnectivityBanner } from "@/components/pwa/ConnectivityBanner";
import { InstallHelpButton } from "@/components/pwa/InstallHelp";
import { useOnline } from "@/pwa/online";

export function LoginPage() {
  const { ready, user, login } = useAuth();
  const navigate = useNavigate();
  const online = useOnline();
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string>();
  const [pending, setPending] = useState(false);

  if (ready && user) return <Navigate to="/" replace />;

  return (
    <div className="flex min-h-dvh flex-col">
      <ConnectivityBanner />
      <div
        className="mx-auto flex w-full max-w-md flex-1 flex-col justify-center px-4 py-10"
        style={{ paddingBottom: "max(2.5rem, env(safe-area-inset-bottom))" }}
      >
        <div className="mb-8 text-center">
          <p className="font-display text-4xl font-semibold text-forest">DairyFarm</p>
          <p className="mt-2 text-sm text-muted">
            Sign in to manage milk, cattle, inventory, and finance.
          </p>
        </div>
        <form
          className="rounded-xl border border-outline bg-white/95 p-5 shadow-sm"
          onSubmit={async (e) => {
            e.preventDefault();
            setError(undefined);
            if (!online) {
              setError("You are offline. Connect to the internet to sign in.");
              return;
            }
            setPending(true);
            try {
              await login(identifier.trim(), password);
              navigate("/", { replace: true });
            } catch (err) {
              setError(
                err instanceof ApiError
                  ? err.message
                  : "Unable to sign in. Check your connection and try again.",
              );
            } finally {
              setPending(false);
            }
          }}
        >
          <div className="mb-3">
            <Label htmlFor="identifier">Email or phone</Label>
            <Input
              id="identifier"
              autoComplete="username"
              inputMode="email"
              value={identifier}
              onChange={(e) => setIdentifier(e.target.value)}
              required
            />
          </div>
          <div className="mb-4">
            <Label htmlFor="password">Password</Label>
            <Input
              id="password"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </div>
          <FieldError message={error} />
          <Button className="mt-3 w-full" type="submit" disabled={pending || !online}>
            {pending ? "Signing in…" : online ? "Sign in" : "Offline"}
          </Button>
        </form>
        <div className="mt-4 flex justify-center">
          <InstallHelpButton />
        </div>
        <p className="mt-3 text-center text-xs text-muted">
          Online-first PWA. Farm data requires a connection. Not a native App Store app.
        </p>
      </div>
    </div>
  );
}
