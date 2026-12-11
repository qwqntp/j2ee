"use client";

import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { IconBell, IconCheck } from "@/components/icons";
import { ApiError } from "@/lib/api";
import { clearSession, ensureSession, useSession } from "@/lib/auth";
import {
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  type InAppNotification,
  type NotificationVariant,
} from "@/lib/notifications";
import { useNotifications } from "@/lib/use-notifications";
import { registerUserRequest } from "@/lib/user-state";
import { NotificationItem } from "./notification-item";

const PAGE_SIZE = 12;
const EMPTY_PAGE = { totalPages: 0, totalElements: 0, hasNext: false };

export const CUSTOMER_NOTIFICATIONS_SIGN_IN_HREF = `/login?next=${encodeURIComponent("/account/notifications")}`;

/** True when the session is gone (refresh already failed inside the API client). */
export function isNotificationUnauthorizedError(error: unknown): boolean {
  return error instanceof ApiError && error.status === 401;
}

function messageOf(error: unknown): string {
  return error instanceof Error && error.message
    ? error.message
    : "Could not load notifications.";
}

export function NotificationListSkeleton({ rows = 4 }: { rows?: number }) {
  return (
    <div role="status" aria-live="polite">
      <span className="sr-only">Loading notifications…</span>
      <div className="divide-y divide-line/60" aria-hidden="true">
        {Array.from({ length: rows }, (_, index) => (
          <div key={index} className="flex items-start gap-3 px-3.5 py-4">
            <span className="size-8 shrink-0 animate-pulse rounded-full bg-sage/25" />
            <span className="min-w-0 flex-1 space-y-2">
              <span className="block h-2.5 w-1/4 animate-pulse rounded bg-sage/25" />
              <span className="block h-3.5 w-1/2 animate-pulse rounded bg-sage/25" />
              <span className="block h-3 w-11/12 animate-pulse rounded bg-sage/20" />
            </span>
          </div>
        ))}
      </div>
    </div>
  );
}

export function NotificationEmpty() {
  return (
    <div role="status" className="px-5 py-9 text-center">
      <span className="relative mx-auto mb-3 grid size-12 place-items-center rounded-full border border-line/80 bg-white/40 text-forest">
        <IconBell className="size-5" />
        <span className="absolute -bottom-0.5 -right-0.5 grid size-4 place-items-center rounded-full border-2 border-ivory bg-forest text-white">
          <IconCheck className="size-2.5" />
        </span>
      </span>
      <p className="font-display text-lg text-charcoal">No new dispatches</p>
      <p className="mx-auto mt-1.5 max-w-[19rem] text-[13px] leading-6 text-muted">
        Your booking, payment and account updates will find their way here.
      </p>
    </div>
  );
}

export function NotificationError({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div role="alert" className="mx-2 my-3 rounded-[3px] border border-terracotta/30 bg-terracotta/5 px-4 py-3">
      <p className="text-sm font-medium text-[#8d392a]">{message}</p>
      <button type="button" onClick={onRetry}
        className="mt-2 min-h-11 rounded-[3px] px-3 text-sm font-semibold text-forest underline underline-offset-4 hover:bg-sage/20">
        Try again
      </button>
    </div>
  );
}

export function NotificationHistory({ variant, accountId }: {
  variant: NotificationVariant;
  accountId?: number;
}) {
  const session = useSession();
  const scopeId = accountId ?? session?.account.id ?? 0;
  // An account change remounts the page state; nothing from the previous account survives.
  return <NotificationHistoryContent key={scopeId} variant={variant} scopeId={scopeId} />;
}

function NotificationHistoryContent({ variant, scopeId }: {
  variant: NotificationVariant;
  scopeId: number;
}) {
  const router = useRouter();
  const { unreadCount, decrementUnread, resetUnread, refreshUnread } = useNotifications({
    accountId: scopeId,
    loadRecent: false,
    poll: false,
  });

  const [page, setPage] = useState(0);
  const [items, setItems] = useState<InAppNotification[]>([]);
  const [pageInfo, setPageInfo] = useState(EMPTY_PAGE);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [markingAll, setMarkingAll] = useState(false);
  const itemsRef = useRef(items);
  const pendingReads = useRef<Set<number>>(new Set());
  const markingAllRef = useRef(false);
  const loadedUnread = items.filter((item) => item.readAt === null).length;
  const effectiveUnread = Math.max(unreadCount, loadedUnread);
  const hasUnread = effectiveUnread > 0;

  useEffect(() => { itemsRef.current = items; }, [items]);

  useEffect(() => {
    let active = true;
    const controller = new AbortController();
    const release = registerUserRequest(controller);
    void (async () => {
      setLoading(true);
      try {
        // Align with the other account pages: a guest goes to sign-in instead
        // of a dead-end "Authentication required" retry.
        if (variant === "customer") {
          const current = await ensureSession();
          if (!active || controller.signal.aborted) return;
          if (!current) {
            router.replace(CUSTOMER_NOTIFICATIONS_SIGN_IN_HREF);
            return;
          }
        }
        const data = await listNotifications(page, PAGE_SIZE, controller.signal);
        if (!active) return;
        setItems(data.content);
        setPageInfo({
          totalPages: data.totalPages,
          totalElements: data.totalElements,
          hasNext: data.hasNext,
        });
        setError(null);
      } catch (err) {
        if (!active || controller.signal.aborted) return;
        if (variant === "customer" && isNotificationUnauthorizedError(err)) {
          clearSession();
          router.replace(CUSTOMER_NOTIFICATIONS_SIGN_IN_HREF);
          return;
        }
        setError(messageOf(err));
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
      release();
      controller.abort();
    };
  }, [page, reloadKey, scopeId, variant, router]);

  const markOne = useCallback(async (notification: InAppNotification) => {
    if (notification.readAt !== null || pendingReads.current.has(notification.id)) return;
    pendingReads.current.add(notification.id);
    const now = new Date().toISOString();
    setItems((current) => current.map((item) =>
      item.id === notification.id ? { ...item, readAt: now } : item));
    decrementUnread();

    const controller = new AbortController();
    const release = registerUserRequest(controller);
    try {
      await markNotificationRead(notification.id, controller.signal);
    } catch {
      if (!controller.signal.aborted) {
        setItems((current) => current.map((item) =>
          item.id === notification.id ? { ...item, readAt: notification.readAt } : item));
        void refreshUnread();
      }
    } finally {
      pendingReads.current.delete(notification.id);
      release();
    }
  }, [decrementUnread, refreshUnread]);

  const markAll = useCallback(async () => {
    if (markingAllRef.current || !hasUnread) return;
    markingAllRef.current = true;
    setMarkingAll(true);
    const snapshot = itemsRef.current;
    const now = new Date().toISOString();
    setItems((current) => current.map((item) => item.readAt === null ? { ...item, readAt: now } : item));
    resetUnread();

    const controller = new AbortController();
    const release = registerUserRequest(controller);
    try {
      await markAllNotificationsRead(controller.signal);
    } catch {
      if (!controller.signal.aborted) {
        setItems(snapshot);
        void refreshUnread();
      }
    } finally {
      markingAllRef.current = false;
      setMarkingAll(false);
      release();
    }
  }, [hasUnread, resetUnread, refreshUnread]);

  const surface = variant === "console"
    ? "admin-panel p-3 sm:p-4"
    : "rounded-[4px] border border-line bg-white/80 p-3 shadow-panel sm:p-5";

  return (
    <section aria-label="Notification history" className={`notification-history ${surface}`}>
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-line/70 px-1 pb-3">
        <p className="text-sm text-muted" aria-live="polite">
          {effectiveUnread > 0 ? `${effectiveUnread} unread notifications` : "All notifications read"}
        </p>
        <button type="button" onClick={() => void markAll()}
          disabled={!hasUnread || markingAll}
          className="btn-secondary min-h-11 px-4 py-2 text-sm disabled:cursor-not-allowed disabled:opacity-60">
          {markingAll ? "Marking…" : "Mark all as read"}
        </button>
      </div>

      {error ? <NotificationError message={error} onRetry={() => setReloadKey((key) => key + 1)} /> : null}
      {loading ? <NotificationListSkeleton /> : null}
      {!loading && !error && items.length === 0 ? <NotificationEmpty /> : null}
      {!loading && !error && items.length > 0 ? (
        <ul className="divide-y divide-line/60">
          {items.map((notification) => (
            <li key={notification.id}>
              <NotificationItem notification={notification} variant={variant}
                onSelect={(item) => { void markOne(item); }} />
            </li>
          ))}
        </ul>
      ) : null}

      <nav aria-label="Notification pages" className="flex flex-wrap items-center justify-between gap-3 border-t border-line/70 px-1 pt-3">
        <button type="button" className="btn-secondary min-h-11 px-4 py-2 text-sm disabled:cursor-not-allowed disabled:opacity-60"
          disabled={page === 0 || loading} onClick={() => setPage((value) => value - 1)}>
          Previous
        </button>
        <p className="text-center text-sm text-muted" aria-live="polite">
          Page {page + 1} of {Math.max(1, pageInfo.totalPages)} · {pageInfo.totalElements} total
        </p>
        <button type="button" className="btn-secondary min-h-11 px-4 py-2 text-sm disabled:cursor-not-allowed disabled:opacity-60"
          disabled={!pageInfo.hasNext || loading} onClick={() => setPage((value) => value + 1)}>
          Next
        </button>
      </nav>
    </section>
  );
}
