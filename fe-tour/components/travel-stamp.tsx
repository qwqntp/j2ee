"use client";

import { motion } from "motion/react";
import { MOTION_EASE } from "@/lib/motion/config";

const STAMP_CONFIG = {
  PAID: {
    ink: "#A34F3D",
    rotate: -10,
    from: -20,
    primary: "PAID",
    secondary: "Payment received",
    primaryClass: "text-[17px] tracking-[0.08em] sm:text-[19px]",
    label: "Paid, payment received",
  },
  COMPLETED: {
    ink: "#45634A",
    rotate: 8,
    from: 20,
    primary: "COMPLETED",
    secondary: "Journey complete",
    primaryClass: "scale-x-[0.8] text-[10px] tracking-[0.02em] whitespace-nowrap sm:text-[11px]",
    label: "Completed, journey complete",
  },
} as const;

export type StampStatus = keyof typeof STAMP_CONFIG;

function StampStar({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 10 10" aria-hidden="true" className={className} fill="currentColor">
      <path d="M5 0 6.2 3.8 10 5 6.2 6.2 5 10 3.8 6.2 0 5 3.8 3.8Z" />
    </svg>
  );
}

export function TravelStamp({
  status,
  reduce,
  delay = 0,
  className = "",
}: {
  status: StampStatus;
  reduce: boolean | null;
  delay?: number;
  className?: string;
}) {
  const config = STAMP_CONFIG[status];

  return (
    <motion.span
      role="img"
      aria-label={config.label}
      initial={reduce ? false : { opacity: 0, scale: 1.3, rotate: config.from }}
      animate={{ opacity: 0.92, scale: 1, rotate: config.rotate }}
      transition={{ duration: 0.22, delay: reduce ? 0 : delay, ease: MOTION_EASE }}
      style={{ color: config.ink }}
      className={`pointer-events-none relative grid size-[68px] shrink-0 place-items-center rounded-full drop-shadow-[0_0_10px_rgba(247,244,236,0.85)] sm:size-[76px] ${className}`}
    >
      <span className="absolute inset-0 rounded-full border-[2.5px] border-current opacity-70" />
      <span className="absolute inset-[7px] rounded-full border border-current opacity-60" />
      <StampStar className="absolute left-1/2 top-[14%] size-1.5 -translate-x-1/2 opacity-70" />
      <StampStar className="absolute bottom-[14%] left-1/2 size-1.5 -translate-x-1/2 opacity-70" />
      <span className="relative flex flex-col items-center text-center">
        <span className={`font-display font-bold uppercase leading-none ${config.primaryClass}`}>
          {config.primary}
        </span>
        <span className="mt-1 text-[6.5px] font-semibold uppercase tracking-[0.18em] sm:text-[7px]">
          {config.secondary}
        </span>
      </span>
    </motion.span>
  );
}
