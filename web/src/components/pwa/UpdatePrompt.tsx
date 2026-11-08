import { useEffect, useState } from "react";
import { Button } from "@/components/ui/Button";

type UpdateSW = (reloadPage?: boolean) => Promise<void>;

export function UpdatePrompt() {
  const [updateSW, setUpdateSW] = useState<UpdateSW | null>(null);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const { registerSW } = await import("virtual:pwa-register");
        const update = registerSW({
          immediate: true,
          onNeedRefresh() {
            if (!cancelled) setReady(true);
          },
          onOfflineReady() {
            // App shell cached — no toast required.
          },
        });
        if (!cancelled) setUpdateSW(() => update);
      } catch {
        // Dev without SW or unsupported browser.
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  if (!ready || !updateSW) return null;

  return (
    <div
      role="status"
      className="fixed inset-x-0 bottom-0 z-[60] border-t border-outline bg-white/95 px-3 py-3 shadow-lg backdrop-blur"
      style={{ paddingBottom: "max(0.75rem, env(safe-area-inset-bottom))" }}
    >
      <div className="mx-auto flex max-w-lg flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <p className="text-sm text-charcoal">A new DairyFarm version is ready.</p>
        <div className="flex gap-2">
          <Button variant="secondary" type="button" onClick={() => setReady(false)}>
            Later
          </Button>
          <Button
            type="button"
            onClick={() => {
              void updateSW(true);
            }}
          >
            Refresh
          </Button>
        </div>
      </div>
    </div>
  );
}
