"use client";

import Link from "next/link";
import { useSession } from "@/lib/auth";

export const CUSTOMER_ONLY_MESSAGE = "Tour reservations are available to customer accounts only.";

export function isOperationalRole(role: string | null | undefined) {
  return role === "ROLE_ADMIN" || role === "ROLE_STAFF";
}

export function ReservationLink({ href, label, className, ariaLabel, showMessage = true }: {
  href: string;
  label: string;
  className?: string;
  ariaLabel?: string;
  showMessage?: boolean;
}) {
  const session = useSession();
  if (isOperationalRole(session?.account.roleName)) {
    return showMessage ? <span className="text-sm text-muted">{CUSTOMER_ONLY_MESSAGE}</span> : null;
  }
  return <Link href={href} className={className} aria-label={ariaLabel}>{label}</Link>;
}
