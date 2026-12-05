"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { IconBellOff } from "@/components/icons";
import { useSession } from "@/lib/auth";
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
          <div key={index} className="flex items-start gap-3 px-2 py-4">
            <span className="size-10 shrink-0 animate-pulse rounded-full bg-sage/25" />
            <span className="min-w-0 flex-1 space-y-2">
              <span className="block h-3.5 w-1/2 animate-pulse rounded bg-sage/25" />
              <span className="block h-3 w-11/12 animate-pulse rounded bg-sage/20" />
              <span className="block h-3 w-3/4 animate-pulse rounded bg-sage/20" />
            </span>
          </div>
        ))}
      </div>
    </div>
  );
}

export function NotificationEmpty() {
  return (
    <div role="status" className="px-4 py-12 text-center">
      <span className="mx-auto mb-4 grid size-11 place-items-center rounded-full bg-sage/20 text-forest">
        <IconBellOff className="size-5" />
      </span>
      <p className="font-display text-xl text-charcoal">You&apos;re all caught up</p>
      <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-muted">
        Booking, payment and account updates will appear here when there is something new.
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
<<<<<<< Updated upstream
  // An account change remounts the page state; nothing from the previous account survives.
  return <NotificationHistoryContent key={scopeId} variant={variant} scopeId={scopeId} />;
}

function NotificationHistoryContent({ variant, scopeId }: {
  variant: NotificationVariant;
  scopeId: number;
}) {
  const { unreadCount, decrementUnread, resetUnread, refreshUnread } = useNotifications({
    accountId: scopeId,
    loadRecent: false,
    poll: false,
=======
  const { unreadCount, decrementUnread, resetUnread, refreshUnread } = useNotifications({
    accountId: scopeId,
    loadRecent: false,
>>>>>>> Stashed changes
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
<<<<<<< Updated upstream
  const loadedUnread = items.filter((item) => item.readAt === null).length;
  const effectiveUnread = Math.max(unreadCount, loadedUnread);
  const hasUnread = effectiveUnread > 0;

  useEffect(() => { itemsRef.current = items; }, [items]);

=======

  useEffect(() => { itemsRef.current = items; }, [items]);

  // No notification data from the previous account survives a scope change.
  useEffect(() => {
    setPage(0);
    setItems([]);
    setPageInfo(EMPTY_PAGE);
    setError(null);
    setLoading(true);
    pendingReads.current.clear();
    markingAllRef.current = false;
    setMarkingAll(false);
  }, [scopeId]);

>>>>>>> Stashed changes
  useEffect(() => {
    let active = true;
    const controller = new AbortController();
    const release = registerUserRequest(controller);
<<<<<<< Updated upstream
    void (async () => {
      setLoading(true);
=======
    setLoading(true);
    void (async () => {
>>>>>>> Stashed changes
      try {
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
        if (active && !controller.signal.aborted) setError(messageOf(err));
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
      release();
      controller.abort();
    };
  }, [page, reloadKey, scopeId]);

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
<<<<<<< Updated upstream
    } catch {
=======
    } catch (err) {
>>>>>>> Stashed changes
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
<<<<<<< Updated upstream
    if (markingAllRef.current || !hasUnread) return;
=======
    if (markingAllRef.current || unreadCount <= 0) return;
>>>>>>> Stashed changes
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
<<<<<<< Updated upstream
    } catch {
=======
    } catch (err) {
>>>>>>> Stashed changes
      if (!controller.signal.aborted) {
        setItems(snapshot);
        void refreshUnread();
      }
    } finally {
      markingAllRef.current = false;
      setMarkingAll(false);
      release();
    }
<<<<<<< Updated upstream
  }, [hasUnread, resetUnread, refreshUnread]);
=======
  }, [resetUnread, refreshUnread, unreadCount]);
>>>>>>> Stashed changes

  const surface = variant === "console"
    ? "admin-panel p-3 sm:p-4"
    : "rounded-[4px] border border-line bg-white/80 p-3 shadow-panel sm:p-5";

  return (
    <section aria-label="Notification history" className={`notification-history ${surface}`}>
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-line/70 px-1 pb-3">
        <p className="text-sm text-muted" aria-live="polite">
<<<<<<< Updated upstream
          {effectiveUnread > 0 ? `${effectiveUnread} unread notifications` : "All notifications read"}
        </p>
        <button type="button" onClick={() => void markAll()}
          disabled={!hasUnread || markingAll}
=======
          {unreadCount > 0 ? `${unreadCount} unread notifications` : "All notifications read"}
        </p>
        <button type="button" onClick={() => void markAll()}
          disabled={unreadCount <= 0 || markingAll}
>>>>>>> Stashed changes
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
