"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ensureSession, getStoredSession, signOut, useSession } from "@/lib/auth";
import { consoleHome, isConsoleRole } from "@/lib/admin-permissions";
import { accountMenuDestination } from "@/lib/account-menu";
import { NotificationBell } from "./notifications/notification-bell";
import { IconArrowRight, IconChevronRight, IconCompass, IconMenu, IconShield, IconUsers } from "./icons";

const links = [
  { href: "/tours", label: "Journeys" },
  { href: "/#destinations", label: "Destinations" },
  { href: "/#stories", label: "Travel notes" },
  { href: "/#why", label: "Why us" },
];

export function SiteHeader() {
  const menu = useRef<HTMLDetailsElement>(null);
  const accountMenu = useRef<HTMLDetailsElement>(null);
  const session = useSession();
  const account = session?.account ?? null;
  const destination = accountMenuDestination(account?.roleName);
  const initial = account?.username.slice(0, 1).toUpperCase() ?? "";
  const router = useRouter();
  const [signingOut, setSigningOut] = useState(false);

  useEffect(() => {
    if (!getStoredSession()) return;
    void ensureSession();
  }, []);

  async function handleSignOut() {
    if (signingOut) return;
    setSigningOut(true);
    accountMenu.current?.removeAttribute("open");
    menu.current?.removeAttribute("open");
    try {
      await signOut();
    } catch {
      // The local session is cleared even when the server call fails.
    } finally {
      setSigningOut(false);
      router.refresh();
    }
  }

  return (
    <header className="site-header sticky top-0 z-40 bg-ivory">
      <div className="site-header-inner flex h-20 items-center justify-between gap-6">
        <Link href="/" className="group flex items-baseline gap-3" aria-label="Hành Trình home">
          <span className="font-display text-[1.65rem] leading-none tracking-tight text-forest">
            Hành Trình
          </span>
          <span className="hidden border-l border-line pl-3 text-[10px] font-medium uppercase tracking-[0.22em] text-muted sm:block">
            Vietnam travel atelier
          </span>
        </Link>

        <nav className="hidden items-center gap-7 text-sm xl:flex" aria-label="Main">
          {links.map((link) => (
            <Link
              key={link.href}
              href={link.href}
              className="text-muted transition-colors hover:text-forest"
            >
              {link.label}
            </Link>
          ))}
        </nav>

        <div className="flex items-center gap-3 xl:justify-self-end">
          {account ? <NotificationBell key={account.id} account={account} variant="customer" /> : null}
          <div className="hidden items-center gap-6 xl:flex">
<<<<<<< Updated upstream
            {account ? (
              <details ref={accountMenu} className="storefront-dropdown relative">
                <summary className="flex min-h-11 cursor-pointer list-none items-center gap-2 py-1 pl-1 pr-3 text-sm transition-colors hover:text-forest [&::-webkit-details-marker]:hidden">
                  <span
                    aria-hidden="true"
                    className="grid h-8 w-8 place-items-center rounded-full bg-forest text-xs font-semibold text-white"
=======
          {account ? (
            <details ref={accountMenu} className="storefront-dropdown relative">
              <summary className="flex min-h-11 cursor-pointer list-none items-center gap-2 py-1 pl-1 pr-3 text-sm transition-colors hover:text-forest [&::-webkit-details-marker]:hidden">
                <span
                  aria-hidden="true"
                  className="grid h-8 w-8 place-items-center rounded-full bg-forest text-xs font-semibold text-white"
                >
                  {initial}
                </span>
                <span className="max-w-32 truncate font-medium text-charcoal">
                  {account.username}
                </span>
                <IconChevronRight className="dropdown-chevron h-3.5 w-3.5 rotate-90 text-muted" />
              </summary>
              <div className="dropdown-panel absolute right-0 top-full mt-2 w-72 rounded-[3px] border border-line bg-ivory p-4 shadow-panel">
                <p className="eyebrow text-terracotta">Signed in</p>
                <p className="mt-2 truncate font-medium text-charcoal">{account.username}</p>
                {isConsoleRole(account.roleName) ? <p className="mt-1 text-xs font-medium text-forest">{account.roleName === "ROLE_STAFF" ? "Staff" : "Administrator"}</p> : null}
                {account.email ? (
                  <p className="truncate text-sm text-muted">{account.email}</p>
                ) : null}
                {destination ? <Link
                  href={destination.href}
                  onClick={() => accountMenu.current?.removeAttribute("open")}
                  className="mt-4 flex min-h-11 items-center gap-2 rounded-[2px] border-t border-line px-3 pt-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                >
                  <IconCompass className="h-4 w-4 text-forest" />
                  {destination.label}
                  <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                </Link> : null}
                <Link
                  href="/account/profile"
                  onClick={() => accountMenu.current?.removeAttribute("open")}
                  className="flex min-h-11 items-center gap-2 rounded-[2px] px-3 py-2 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                >
                  <IconUsers className="h-4 w-4 text-forest" />
                  Profile
                  <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                </Link>
                {isConsoleRole(account.roleName) ? (
                  <Link
                    href={consoleHome(account.roleName)}
                    onClick={() => accountMenu.current?.removeAttribute("open")}
                    className="flex min-h-11 items-center gap-2 rounded-[2px] border-t border-line px-3 pt-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
>>>>>>> Stashed changes
                  >
                    {initial}
                  </span>
                  <span className="max-w-32 truncate font-medium text-charcoal">
                    {account.username}
                  </span>
                  <IconChevronRight className="dropdown-chevron h-3.5 w-3.5 rotate-90 text-muted" />
                </summary>
                <div className="dropdown-panel absolute right-0 top-full mt-2 w-72 rounded-[3px] border border-line bg-ivory p-4 shadow-panel">
                  <p className="eyebrow text-terracotta">Signed in</p>
                  <p className="mt-2 truncate font-medium text-charcoal">{account.username}</p>
                  {isConsoleRole(account.roleName) ? <p className="mt-1 text-xs font-medium text-forest">{account.roleName === "ROLE_STAFF" ? "Staff" : "Administrator"}</p> : null}
                  {account.email ? (
                    <p className="truncate text-sm text-muted">{account.email}</p>
                  ) : null}
                  {destination ? <Link
                    href={destination.href}
                    onClick={() => accountMenu.current?.removeAttribute("open")}
                    className="mt-4 flex min-h-11 items-center gap-2 rounded-[2px] border-t border-line px-3 pt-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                  >
                    <IconCompass className="h-4 w-4 text-forest" />
                    {destination.label}
                    <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                  </Link> : null}
                  <Link
                    href="/account/profile"
                    onClick={() => accountMenu.current?.removeAttribute("open")}
                    className="flex min-h-11 items-center gap-2 rounded-[2px] px-3 py-2 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                  >
                    <IconUsers className="h-4 w-4 text-forest" />
                    Profile
                    <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                  </Link>
<<<<<<< Updated upstream
                  {isConsoleRole(account.roleName) ? (
=======
                ) : null}
                <div className="border-t border-line pt-2">
                  <button
                    type="button"
                    onClick={handleSignOut}
                    disabled={signingOut}
                    className="flex min-h-11 w-full items-center gap-2 rounded-[2px] px-3 py-2 text-left text-sm font-medium text-terracotta transition-colors hover:bg-terracotta/10 disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    <IconArrowRight className="h-4 w-4" />
                    {signingOut ? "Signing out…" : "Sign out"}
                  </button>
                </div>
              </div>
            </details>
          ) : (
            <Link
              href="/login"
              className="text-sm font-medium text-muted transition-colors hover:text-forest"
            >
              Sign in
            </Link>
          )}

          <Link href="/tours" className="btn-primary">
            Find a journey
            <IconArrowRight className="h-4 w-4" />
          </Link>
          </div>
        </div>

        <details ref={menu} className="storefront-dropdown relative xl:hidden">
          <summary className="grid h-11 w-11 cursor-pointer list-none place-items-center rounded-[3px] border border-line text-charcoal transition-colors hover:border-forest hover:text-forest [&::-webkit-details-marker]:hidden">
            <IconMenu />
            <span className="sr-only">Open menu</span>
          </summary>
          <div className="dropdown-panel absolute right-0 top-full mt-2 w-64 rounded-[3px] border border-line bg-ivory p-2 shadow-panel">
            <nav
              aria-label="Mobile"
              className="flex flex-col"
              onClick={() => menu.current?.removeAttribute("open")}
            >
              {links.map((link) => (
                <Link
                  key={link.href}
                  href={link.href}
                  className="rounded-[2px] px-4 py-3 text-sm font-medium text-muted transition-colors hover:bg-sage/20 hover:text-forest"
                >
                  {link.label}
                </Link>
              ))}
              <Link href="/tours" className="btn-primary mt-2">
                Find a journey
                <IconArrowRight className="h-4 w-4" />
              </Link>

              <div className="mt-2 border-t border-line pt-2">
                {account ? (
                  <>
                    <div className="flex items-center gap-3 px-4 py-3">
                      <span
                        aria-hidden="true"
                        className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-forest text-xs font-semibold text-white"
                      >
                        {initial}
                      </span>
                      <div className="min-w-0">
                        <p className="truncate text-sm font-medium text-charcoal">
                          {account.username}
                        </p>
                        {isConsoleRole(account.roleName) ? <p className="text-xs font-medium text-forest">{account.roleName === "ROLE_STAFF" ? "Staff" : "Administrator"}</p> : null}
                        {account.email ? (
                          <p className="truncate text-xs text-muted">{account.email}</p>
                        ) : null}
                      </div>
                    </div>
                    {destination ? <Link
                      href={destination.href}
                      className="flex min-h-11 items-center gap-2 rounded-[2px] px-4 py-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                    >
                      <IconCompass className="h-4 w-4 text-forest" />
                      {destination.label}
                      <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                    </Link> : null}
>>>>>>> Stashed changes
                    <Link
                      href={consoleHome(account.roleName)}
                      onClick={() => accountMenu.current?.removeAttribute("open")}
                      className="flex min-h-11 items-center gap-2 rounded-[2px] border-t border-line px-3 pt-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                    >
                      <IconShield className="h-4 w-4 text-forest" />
                      Admin console
                      <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                    </Link>
                  ) : null}
                  <div className="border-t border-line pt-2">
                    <button
                      type="button"
                      onClick={handleSignOut}
                      disabled={signingOut}
                      className="flex min-h-11 w-full items-center gap-2 rounded-[2px] px-3 py-2 text-left text-sm font-medium text-terracotta transition-colors hover:bg-terracotta/10 disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      <IconArrowRight className="h-4 w-4" />
                      {signingOut ? "Signing out…" : "Sign out"}
                    </button>
                  </div>
                </div>
              </details>
            ) : (
              <Link
                href="/login"
                className="text-sm font-medium text-muted transition-colors hover:text-forest"
              >
                Sign in
              </Link>
            )}

            <Link href="/tours" className="btn-primary">
              Find a journey
              <IconArrowRight className="h-4 w-4" />
            </Link>
          </div>

          <details ref={menu} className="storefront-dropdown relative xl:hidden">
            <summary className="grid h-11 w-11 cursor-pointer list-none place-items-center rounded-[3px] border border-line text-charcoal transition-colors hover:border-forest hover:text-forest [&::-webkit-details-marker]:hidden">
              <IconMenu />
              <span className="sr-only">Open menu</span>
            </summary>
            <div className="dropdown-panel absolute right-0 top-full mt-2 w-64 rounded-[3px] border border-line bg-ivory p-2 shadow-panel">
              <nav
                aria-label="Mobile"
                className="flex flex-col"
                onClick={() => menu.current?.removeAttribute("open")}
              >
                {links.map((link) => (
                  <Link
                    key={link.href}
                    href={link.href}
                    className="rounded-[2px] px-4 py-3 text-sm font-medium text-muted transition-colors hover:bg-sage/20 hover:text-forest"
                  >
                    {link.label}
                  </Link>
                ))}
                <Link href="/tours" className="btn-primary mt-2">
                  Find a journey
                  <IconArrowRight className="h-4 w-4" />
                </Link>

                <div className="mt-2 border-t border-line pt-2">
                  {account ? (
                    <>
                      <div className="flex items-center gap-3 px-4 py-3">
                        <span
                          aria-hidden="true"
                          className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-forest text-xs font-semibold text-white"
                        >
                          {initial}
                        </span>
                        <div className="min-w-0">
                          <p className="truncate text-sm font-medium text-charcoal">
                            {account.username}
                          </p>
                          {isConsoleRole(account.roleName) ? <p className="text-xs font-medium text-forest">{account.roleName === "ROLE_STAFF" ? "Staff" : "Administrator"}</p> : null}
                          {account.email ? (
                            <p className="truncate text-xs text-muted">{account.email}</p>
                          ) : null}
                        </div>
                      </div>
                      {destination ? <Link
                        href={destination.href}
                        className="flex min-h-11 items-center gap-2 rounded-[2px] px-4 py-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                      >
                        <IconCompass className="h-4 w-4 text-forest" />
                        {destination.label}
                        <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                      </Link> : null}
                      <Link
                        href="/account/profile"
                        className="flex min-h-11 items-center gap-2 rounded-[2px] px-4 py-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                      >
                        <IconUsers className="h-4 w-4 text-forest" />
                        Profile
                        <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                      </Link>
                      {isConsoleRole(account.roleName) ? (
                        <Link
                          href={consoleHome(account.roleName)}
                          className="flex min-h-11 items-center gap-2 rounded-[2px] px-4 py-3 text-sm font-medium text-charcoal transition-colors hover:bg-sage/20 hover:text-forest"
                        >
                          <IconShield className="h-4 w-4 text-forest" />
                          Admin console
                          <IconChevronRight className="ml-auto h-3.5 w-3.5 text-muted" />
                        </Link>
                      ) : null}
                      <button
                        type="button"
                        onClick={handleSignOut}
                        disabled={signingOut}
                        className="flex min-h-11 w-full items-center gap-2 rounded-[2px] px-4 py-3 text-left text-sm font-medium text-terracotta transition-colors hover:bg-terracotta/10 disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        <IconArrowRight className="h-4 w-4" />
                        {signingOut ? "Signing out…" : "Sign out"}
                      </button>
                    </>
                  ) : (
                    <Link
                      href="/login"
                      className="block rounded-[2px] px-4 py-3 text-sm font-medium text-muted transition-colors hover:bg-sage/20 hover:text-forest"
                    >
                      Sign in
                    </Link>
                  )}
                </div>
              </nav>
            </div>
          </details>
        </div>
      </div>
    </header>
  );
}
