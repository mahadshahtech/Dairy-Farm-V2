import { useOnline } from "@/pwa/online";

export function ConnectivityBanner() {
  const online = useOnline();
  if (online) return null;

  return (
    <div
      role="status"
      className="border-b border-amber/40 bg-amber/20 px-3 py-2 text-center text-sm font-medium text-charcoal"
      style={{ paddingTop: "max(0.5rem, env(safe-area-inset-top))" }}
    >
      You are offline. DairyFarm needs a connection for farm data and saves. The app shell may still
      open; writes stay disabled until you reconnect.
    </div>
  );
}
