import { cn } from "@/lib/cn";

export function Badge({
  children,
  tone = "neutral",
}: {
  children: React.ReactNode;
  tone?: "neutral" | "success" | "warn" | "danger" | "info";
}) {
  return (
    <span
      className={cn(
        "inline-flex items-center rounded-full px-2 py-0.5 text-[11px] font-semibold",
        tone === "neutral" && "bg-soft-sage text-forest",
        tone === "success" && "bg-mint text-profit",
        tone === "warn" && "bg-[#FFE8D6] text-[#9A5B1A]",
        tone === "danger" && "bg-[#FFE5DE] text-coral",
        tone === "info" && "bg-[#D6E6FF] text-milk",
      )}
    >
      {children}
    </span>
  );
}
