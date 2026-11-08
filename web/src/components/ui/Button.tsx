import { cn } from "@/lib/cn";
import type { ButtonHTMLAttributes } from "react";

type Variant = "primary" | "secondary" | "ghost" | "danger";

const styles: Record<Variant, string> = {
  primary: "bg-forest text-cream hover:bg-leaf disabled:opacity-50 shadow-sm",
  secondary:
    "bg-white text-forest border border-outline hover:bg-soft-sage disabled:opacity-50",
  ghost: "bg-transparent text-forest hover:bg-soft-sage disabled:opacity-50",
  danger: "bg-coral text-white hover:opacity-90 disabled:opacity-50 shadow-sm",
};

export function Button({
  className,
  variant = "primary",
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return (
    <button
      className={cn(
        "inline-flex min-h-11 items-center justify-center gap-2 rounded-md px-3.5 text-sm font-semibold transition",
        styles[variant],
        className,
      )}
      {...props}
    />
  );
}
