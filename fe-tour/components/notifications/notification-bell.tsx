"use client";

import Link from "next/link";
import { useEffect, useId, useRef, useState } from "react";
import { IconBell } from "@/components/icons";
import { formatUnreadCount, notificationsPath, type NotificationVariant } from "@/lib/notifications";
import { useNotifications } from "@/lib/use-notifications";
import type { Account } from "@/lib/types";
import { NotificationEmpty, NotificationError, NotificationListSkeleton } from "./notification-history";
import { NotificationItem } from "./notification-item";

type Props = {
  account: Account;
  variant: NotificationVariant;
  className?: string;
};

/** One bell per account surface; callers key it by account id. */
export function NotificationBell({ account, variant, className = "" }: Props) {
  const panelId = useId();
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const [open, setOpen] = useState(false);
  const {
    unreadCount, recent, recentLoading, recentError, markingAll,
    refreshAll, refreshRecent, markRead, markAllRead,
  } = useNotifications({ accountId: account.id, recentSize: 6 });

  useEffect(() => {
    if (!open) return;
    function onPointerDown(event: PointerEvent) {
      if (!root.current?.contains(event.target as Node)) setOpen(false);
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      setOpen(false);
      button.current?.focus();
    }
    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  // A failed count fetch must not hide unread items that are already on screen.
  const recentUnread = recent.filter((item) => item.readAt === null).length;
  const effectiveUnread = Math.max(unreadCount, recentUnread);
  const badge = formatUnreadCount(effectiveUnread);
  const hasUnread = effectiveUnread > 0;
  const isEmpty = !recentLoading && !recentError && recent.length === 0;
  const showMarkAll = !isEmpty && hasUnread;
  const buttonSurface = variant === "console"
    ? "rounded-lg border border-line/80 bg-white text-forest hover:bg-ivory"
    : "rounded-full border border-forest/15 bg-ivory/70 text-forest backdrop-blur hover:border-forest/30 hover:bg-ivory";

  function toggle() {
    const next = !open;
    setOpen(next);
    if (next) refreshAll();
  }

  return (
    <div ref={root} className={`relative inline-flex shrink-0 ${className}`}>
      <button
        ref={button}
        type="button"
        onClick={toggle}
        aria-label={`Notifications, ${effectiveUnread} unread`}
        aria-expanded={open}
        aria-controls={panelId}
        className={`relative grid size-10 cursor-pointer place-items-center transition-colors ${buttonSurface}`}
      >
        <IconBell className="size-5" />
        {badge ? (
          <span aria-hidden="true" className={`absolute -right-1 -top-1 grid min-w-5 place-items-center rounded-full px-1 text-[10px] font-bold leading-5 text-white ${variant === "console" ? "bg-forest ring-2 ring-white" : "bg-forest ring-2 ring-ivory"}`}>
            {badge}
          </span>
        ) : null}
      </button>
      <span className="sr-only" aria-live="polite" aria-atomic="true">
        {effectiveUnread > 0 ? `${effectiveUnread} unread notifications` : "No unread notifications"}
      </span>

      <div
        id={panelId}
        data-open={open}
        data-state={open ? "open" : "closed"}
        aria-hidden={open ? undefined : true}
        inert={open ? undefined : true}
        className="notification-panel absolute right-0 top-full z-30 mt-2 flex max-xl:-right-12 flex-col overflow-hidden rounded-md border border-line/90 shadow-panel"
        style={{ width: "min(24rem, calc(100vw - 4rem))", maxHeight: "min(70vh, 36rem)" }}
      >
        <div className="flex items-end justify-between gap-4 border-b border-line/70 px-4 pb-3 pt-3.5">
          <div className="min-w-0">
            <p className="text-[9px] font-semibold uppercase tracking-[0.24em] text-[#8d4e32]">
              Travel dispatches
            </p>
            <h2 className="mt-1 font-display text-[1.35rem] leading-none text-charcoal">Notifications</h2>
          </div>
          <p className="shrink-0 pb-0.5 text-[11px] text-muted" aria-live="polite">
            {recentLoading ? "Checking…" : effectiveUnread > 0 ? `${effectiveUnread} unread` : "All caught up"}
          </p>
        </div>

        <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain" aria-busy={recentLoading}>
          {recentLoading ? <NotificationListSkeleton rows={3} /> : null}
          {!recentLoading && recentError ? (
            <NotificationError message={recentError} onRetry={() => { void refreshRecent(); }} />
          ) : null}
          {!recentLoading && !recentError && recent.length === 0 ? <NotificationEmpty /> : null}
          {!recentLoading && !recentError && recent.length > 0 ? (
            <ul className="divide-y divide-line/60 py-1">
              {recent.slice(0, 6).map((notification) => (
                <li key={notification.id}>
                  <NotificationItem
                    notification={notification}
                    variant={variant}
                    compact
                    onSelect={(item) => {
                      setOpen(false);
                      void markRead(item);
                    }}
                  />
                </li>
              ))}
            </ul>
          ) : null}
        </div>

        <div className="flex items-center justify-between gap-2 border-t border-line/70 px-3 py-2">
          {showMarkAll ? (
            <button type="button" onClick={() => { void markAllRead(); }}
              disabled={markingAll}
              className="min-h-11 rounded-[5px] px-2 text-[11px] font-semibold text-forest transition-colors hover:text-forest-deep hover:underline hover:underline-offset-4 disabled:cursor-not-allowed disabled:opacity-50">
              {markingAll ? "Marking…" : "Mark all as read"}
            </button>
          ) : null}
          <Link href={notificationsPath(variant)} onClick={() => setOpen(false)}
            className="ml-auto flex min-h-11 items-center rounded-[5px] px-2 text-[11px] font-semibold text-forest transition-colors hover:text-forest-deep hover:underline hover:underline-offset-4">
            {isEmpty ? "View notification history" : "View all notifications"}
          </Link>
        </div>
      </div>
    </div>
  );
}
