import { cn } from "@/lib/cn";

export function Card({
  className,
  children,
}: {
  className?: string;
  children: React.ReactNode;
}) {
  return (
    <section
      className={cn(
        "rounded-lg border border-outline/80 bg-surface/95 p-3 shadow-[0_1px_2px_rgb(27_31_28/0.04)]",
        className,
      )}
    >
      {children}
    </section>
  );
}

export function CardTitle({ children }: { children: React.ReactNode }) {
  return <h2 className="text-sm font-semibold text-charcoal">{children}</h2>;
}
