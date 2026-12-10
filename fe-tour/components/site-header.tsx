"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ensureSession, getStoredSession, signOut, useSession } from "@/lib/auth";
import { consoleHome, isConsoleRole } from "@/lib/admin-permissions";
import { accountMenuDestination } from "@/lib/account-menu";
import { NotificationBell } from "./notifications/notification-bell";
import { IconArrowRight, IconChevronRight, IconCompass, IconLogout, IconMenu, IconShield, IconTicket, IconUser } from "./icons";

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
  const avatarInitials = (() => {
    const [first, second] = (account?.username ?? "").split(/[^a-zA-Z]+/).filter(Boolean);
    if (first && second) return `${first[0]}${second[0]}`.toUpperCase();
    if (first) return first.slice(0, 2).toUpperCase();
    return "";
  })();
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
              className="nav-link text-muted transition-colors hover:text-forest"
            >
              {link.label}
            </Link>
          ))}
        </nav>

        <div className="flex items-center gap-3 xl:justify-self-end">
          {account ? <NotificationBell key={account.id} account={account} variant="customer" /> : null}
          <div className="hidden items-center gap-6 xl:flex">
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
                <div className="dropdown-panel absolute right-0 top-full mt-2 w-80 max-w-[calc(100vw-2rem)] rounded-[3px] border border-line bg-ivory p-4 shadow-panel">
                  <div className="relative overflow-hidden px-1 pb-4">
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 200 120"
                      className="pointer-events-none absolute -right-8 -top-10 w-44 text-sage/35"
                      fill="none"
                      stroke="currentColor"
                    >
                      <path d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
                      <path transform="translate(101 75) scale(0.72) translate(-101 -75)" d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
                      <path transform="translate(101 75) scale(0.44) translate(-101 -75)" d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
                    </svg>
                    <p className="eyebrow relative text-terracotta">Your travel desk</p>
                    <div className="relative mt-3 flex items-center gap-3">
                      <span
                        aria-hidden="true"
                        className="grid h-11 w-11 shrink-0 place-items-center rounded-full bg-forest text-sm font-semibold tracking-wide text-white ring-1 ring-forest/20"
                      >
                        {avatarInitials || <IconCompass className="h-5 w-5" />}
                      </span>
                      <div className="min-w-0">
                        <p className="truncate text-[15px] font-semibold leading-tight text-charcoal">{account.username}</p>
                        {isConsoleRole(account.roleName) ? <p className="mt-0.5 text-xs font-medium text-forest">{account.roleName === "ROLE_STAFF" ? "Staff" : "Administrator"}</p> : null}
                        {account.email ? (
                          <p className="mt-0.5 truncate text-xs text-muted">{account.email}</p>
                        ) : null}
                      </div>
                    </div>
                  </div>
                  <div className="border-t border-line pt-3">
                    {destination ? (
                      <Link
                        href={destination.href}
                        onClick={() => accountMenu.current?.removeAttribute("open")}
                        className="group flex items-center gap-3 rounded-[6px] border border-sage/50 bg-sage/20 px-3 py-2.5 transition-colors hover:bg-sage/30"
                      >
                        <span aria-hidden="true" className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-forest/15 bg-ivory text-forest">
                          <IconTicket className="h-[18px] w-[18px]" />
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block truncate text-sm font-semibold text-forest-deep">{destination.label}</span>
                          <span className="mt-0.5 block text-xs leading-snug text-muted">Your trips &amp; departures</span>
                        </span>
                        <IconChevronRight className="h-4 w-4 shrink-0 text-forest/70 transition-transform group-hover:translate-x-0.5 motion-reduce:transform-none" />
                      </Link>
                    ) : null}
                    <Link
                      href="/account/profile"
                      onClick={() => accountMenu.current?.removeAttribute("open")}
                      className={`group flex items-center gap-3 rounded-[6px] px-3 py-2.5 transition-colors hover:bg-sage/15 ${destination ? "mt-1.5" : ""}`}
                    >
                      <span aria-hidden="true" className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-line bg-white/60 text-muted transition-colors group-hover:text-forest">
                        <IconUser className="h-[18px] w-[18px]" />
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-sm font-medium text-charcoal">Profile</span>
                        <span className="mt-0.5 block text-xs leading-snug text-muted">Personal details &amp; preferences</span>
                      </span>
                      <IconChevronRight className="h-4 w-4 shrink-0 text-muted transition-transform group-hover:translate-x-0.5 motion-reduce:transform-none" />
                    </Link>
                    {isConsoleRole(account.roleName) ? (
                      <Link
                        href={consoleHome(account.roleName)}
                        onClick={() => accountMenu.current?.removeAttribute("open")}
                        className={`group flex items-center gap-3 rounded-[6px] px-3 py-2.5 transition-colors hover:bg-sage/15 ${destination ? "mt-1.5" : ""}`}
                      >
                        <span aria-hidden="true" className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-line bg-white/60 text-muted transition-colors group-hover:text-forest">
                          <IconShield className="h-[18px] w-[18px]" />
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block truncate text-sm font-medium text-charcoal">Admin console</span>
                        </span>
                        <IconChevronRight className="h-4 w-4 shrink-0 text-muted transition-transform group-hover:translate-x-0.5 motion-reduce:transform-none" />
                      </Link>
                    ) : null}
                  </div>
                  <div className="mt-3 border-t border-line pt-2">
                    <button
                      type="button"
                      onClick={handleSignOut}
                      disabled={signingOut}
                      className="flex min-h-11 w-full items-center gap-3 rounded-[6px] px-3 py-2 text-left text-sm font-medium text-terracotta transition-colors hover:bg-terracotta/10 disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      <IconLogout className="h-4 w-4 shrink-0" />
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

          </div>

          <details ref={menu} className="storefront-dropdown relative xl:hidden">
            <summary className="grid h-11 w-11 cursor-pointer list-none place-items-center rounded-[3px] border border-line text-charcoal transition-colors hover:border-forest hover:text-forest [&::-webkit-details-marker]:hidden">
              <IconMenu />
              <span className="sr-only">Open menu</span>
            </summary>
            <div className="dropdown-panel absolute right-0 top-full mt-2 w-72 max-w-[calc(100vw-2rem)] rounded-[3px] border border-line bg-ivory p-2 shadow-panel">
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
                      <div className="px-4 pb-2 pt-3">
                        <p className="eyebrow text-terracotta">Your travel desk</p>
                        <div className="mt-2.5 flex items-center gap-3">
                          <span
                            aria-hidden="true"
                            className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-forest text-xs font-semibold text-white ring-1 ring-forest/20"
                          >
                            {avatarInitials || <IconCompass className="h-4 w-4" />}
                          </span>
                          <div className="min-w-0">
                            <p className="truncate text-sm font-semibold leading-tight text-charcoal">
                              {account.username}
                            </p>
                            {isConsoleRole(account.roleName) ? <p className="mt-0.5 text-xs font-medium text-forest">{account.roleName === "ROLE_STAFF" ? "Staff" : "Administrator"}</p> : null}
                            {account.email ? (
                              <p className="mt-0.5 truncate text-xs text-muted">{account.email}</p>
                            ) : null}
                          </div>
                        </div>
                      </div>
                      {destination ? (
                        <Link
                          href={destination.href}
                          className="group mx-2 flex items-center gap-3 rounded-[6px] border border-sage/50 bg-sage/20 px-3 py-2.5 transition-colors hover:bg-sage/30"
                        >
                          <span aria-hidden="true" className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-forest/15 bg-ivory text-forest">
                            <IconTicket className="h-[18px] w-[18px]" />
                          </span>
                          <span className="min-w-0 flex-1">
                            <span className="block truncate text-sm font-semibold text-forest-deep">{destination.label}</span>
                            <span className="mt-0.5 block text-xs leading-snug text-muted">Your trips &amp; departures</span>
                          </span>
                          <IconChevronRight className="h-4 w-4 shrink-0 text-forest/70 transition-transform group-hover:translate-x-0.5 motion-reduce:transform-none" />
                        </Link>
                      ) : null}
                      <Link
                        href="/account/profile"
                        className={`group mx-2 flex items-center gap-3 rounded-[6px] px-3 py-2.5 transition-colors hover:bg-sage/15 ${destination ? "mt-1.5" : "mt-2"}`}
                      >
                        <span aria-hidden="true" className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-line bg-white/60 text-muted transition-colors group-hover:text-forest">
                          <IconUser className="h-[18px] w-[18px]" />
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block truncate text-sm font-medium text-charcoal">Profile</span>
                          <span className="mt-0.5 block text-xs leading-snug text-muted">Personal details &amp; preferences</span>
                        </span>
                        <IconChevronRight className="h-4 w-4 shrink-0 text-muted transition-transform group-hover:translate-x-0.5 motion-reduce:transform-none" />
                      </Link>
                      {isConsoleRole(account.roleName) ? (
                        <Link
                          href={consoleHome(account.roleName)}
                          className="group mx-2 mt-1.5 flex items-center gap-3 rounded-[6px] px-3 py-2.5 transition-colors hover:bg-sage/15"
                        >
                          <span aria-hidden="true" className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-line bg-white/60 text-muted transition-colors group-hover:text-forest">
                            <IconShield className="h-[18px] w-[18px]" />
                          </span>
                          <span className="min-w-0 flex-1">
                            <span className="block truncate text-sm font-medium text-charcoal">Admin console</span>
                          </span>
                          <IconChevronRight className="h-4 w-4 shrink-0 text-muted transition-transform group-hover:translate-x-0.5 motion-reduce:transform-none" />
                        </Link>
                      ) : null}
                      <div className="mx-2 mt-2 border-t border-line pt-1">
                        <button
                          type="button"
                          onClick={handleSignOut}
                          disabled={signingOut}
                          className="flex min-h-11 w-full items-center gap-3 rounded-[6px] px-3 py-2 text-left text-sm font-medium text-terracotta transition-colors hover:bg-terracotta/10 disabled:cursor-not-allowed disabled:opacity-60"
                        >
                          <IconLogout className="h-4 w-4 shrink-0" />
                          {signingOut ? "Signing out…" : "Sign out"}
                        </button>
                      </div>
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
