"use client";

import Link from "next/link";
import { useEffect, useState, type ReactNode } from "react";
import { ensureSession, useSession } from "@/lib/auth";
import { CUSTOMER_ONLY_MESSAGE, isOperationalRole } from "./reservation-link";

export function CheckoutAccessContent({ role, children }: {
  role: string | null;
  children: ReactNode;
}) {
  if (isOperationalRole(role)) {
    return <section className="shell py-16">
      <p className="text-sm text-muted">{CUSTOMER_ONLY_MESSAGE}</p>
      <Link href="/tours" className="btn-secondary mt-5">Browse journeys</Link>
    </section>;
  }
  return children;
}

export function CheckoutAccess({ children }: { children: ReactNode }) {
  const stored = useSession();
  const [checked, setChecked] = useState(false);
  const [role, setRole] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void ensureSession().then((session) => {
      if (active) {
        setRole(session?.account.roleName ?? null);
        setChecked(true);
      }
    });
    return () => { active = false; };
  }, [stored?.account.id, stored?.account.roleName]);

  if (isOperationalRole(stored?.account.roleName)) {
    return <CheckoutAccessContent role={stored?.account.roleName ?? null}>{children}</CheckoutAccessContent>;
  }
  if (!checked) return <p className="shell py-16 text-sm text-muted">Checking your session…</p>;
  return <CheckoutAccessContent role={role}>{children}</CheckoutAccessContent>;
}
