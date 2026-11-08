import { useEffect, useState } from "react";
import { Button } from "@/components/ui/Button";
import { Modal } from "@/components/ui/Modal";

const DISMISS_KEY = "df_install_help_dismissed_v1";

function isIosSafari(): boolean {
  if (typeof navigator === "undefined") return false;
  const ua = navigator.userAgent;
  const iOS = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  const webkit = /WebKit/.test(ua);
  const notChrome = !/CriOS|FxiOS|EdgiOS/.test(ua);
  return iOS && webkit && notChrome;
}

function isStandalone(): boolean {
  if (typeof window === "undefined") return false;
  const mq = window.matchMedia("(display-mode: standalone)").matches;
  const iosStandalone = "standalone" in navigator && Boolean((navigator as Navigator & { standalone?: boolean }).standalone);
  return mq || iosStandalone;
}

export function InstallHelpButton() {
  const [open, setOpen] = useState(false);
  return (
    <>
      <Button variant="ghost" type="button" className="min-h-11 px-2 text-xs" onClick={() => setOpen(true)}>
        Install
      </Button>
      <InstallHelpModal open={open} onClose={() => setOpen(false)} />
    </>
  );
}

export function InstallHelpAutoHint() {
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (typeof window === "undefined") return;
    if (isStandalone()) return;
    if (!isIosSafari()) return;
    if (sessionStorage.getItem(DISMISS_KEY) === "1") return;
    const t = window.setTimeout(() => setOpen(true), 1800);
    return () => window.clearTimeout(t);
  }, []);

  return (
    <InstallHelpModal
      open={open}
      onClose={() => {
        sessionStorage.setItem(DISMISS_KEY, "1");
        setOpen(false);
      }}
    />
  );
}

function InstallHelpModal({ open, onClose }: { open: boolean; onClose: () => void }) {
  return (
    <Modal open={open} title="Install DairyFarm" onClose={onClose}>
      <div className="space-y-3 text-sm text-charcoal">
        <p className="text-muted">
          DairyFarm is a progressive web app. On iPhone Safari it installs from the Share menu — there is no App
          Store listing.
        </p>
        <ol className="list-decimal space-y-2 pl-5">
          <li>Open this site in <strong>Safari</strong> (not Chrome or in-app browsers).</li>
          <li>Tap the <strong>Share</strong> button.</li>
          <li>Choose <strong>Add to Home Screen</strong>.</li>
          <li>Confirm the name <strong>DairyFarm</strong>, then tap <strong>Add</strong>.</li>
        </ol>
        <p className="text-muted">
          Launch from the home screen for a standalone look. You still need a network connection for farm data and
          saves — offline sync is not available on this PWA.
        </p>
        <p className="text-xs text-muted">
          Android Chrome: use the browser Install / Add to Home screen prompt when offered. Desktop Chrome/Edge: Install
          from the address bar menu when available.
        </p>
      </div>
    </Modal>
  );
}
