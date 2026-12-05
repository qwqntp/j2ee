"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import {
  getUnreadCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  type InAppNotification,
} from "./notifications";
import { registerPerUserCleanup, registerUserRequest } from "./user-state";

const POLL_INTERVAL_MS = 30_000;

type Options = {
  accountId: number;
  recentSize?: number;
  /** The bell needs the recent list; the history page fetches its own paged list. */
  loadRecent?: boolean;
<<<<<<< Updated upstream
  /** History sits under the polling header bell, so it only fetches on mount. */
  poll?: boolean;
=======
>>>>>>> Stashed changes
};

function messageOf(error: unknown): string {
  return error instanceof Error && error.message
    ? error.message
    : "Could not load notifications.";
}

/**
 * One poll/refresh lifecycle per mounted notification surface. Callers key the
 * bell by account id, so every account change starts with empty state.
 */
<<<<<<< Updated upstream
export function useNotifications({ accountId, recentSize = 6, loadRecent = true, poll = true }: Options) {
=======
export function useNotifications({ accountId, recentSize = 6, loadRecent = true }: Options) {
>>>>>>> Stashed changes
  const [unreadCount, setUnreadCount] = useState(0);
  const [recent, setRecent] = useState<InAppNotification[]>([]);
  const [recentLoading, setRecentLoading] = useState(true);
  const [recentError, setRecentError] = useState<string | null>(null);
  const [markingAll, setMarkingAll] = useState(false);

  const controllers = useRef<Set<AbortController>>(new Set());
  const countPending = useRef(false);
  const recentPending = useRef(false);
  const pendingIds = useRef<Set<number>>(new Set());
  const markingAllRef = useRef(false);

  const track = useCallback((controller: AbortController) => {
    controllers.current.add(controller);
    const unregister = registerUserRequest(controller);
    return () => {
      unregister();
      controllers.current.delete(controller);
    };
  }, []);

  const abortAll = useCallback(() => {
    for (const controller of controllers.current) controller.abort();
    controllers.current.clear();
    countPending.current = false;
    recentPending.current = false;
    pendingIds.current.clear();
    markingAllRef.current = false;
  }, []);

  const refreshUnread = useCallback(async () => {
    if (countPending.current) return;
    countPending.current = true;
    const controller = new AbortController();
    const release = track(controller);
    try {
      const count = await getUnreadCount(controller.signal);
      if (!controller.signal.aborted) setUnreadCount(count);
    } catch {
      // A failed poll keeps the last known count; it never signs the user out.
    } finally {
      countPending.current = false;
      release();
    }
  }, [track]);

  const refreshRecent = useCallback(async () => {
    if (!loadRecent || recentPending.current) return;
    recentPending.current = true;
    const controller = new AbortController();
    const release = track(controller);
    setRecentLoading(true);
    try {
      const page = await listNotifications(0, recentSize, controller.signal);
      if (!controller.signal.aborted) {
        setRecent(page.content);
        setRecentError(null);
      }
    } catch (error) {
      if (!controller.signal.aborted) setRecentError(messageOf(error));
    } finally {
      if (!controller.signal.aborted) setRecentLoading(false);
      recentPending.current = false;
      release();
    }
  }, [loadRecent, recentSize, track]);

  const reset = useCallback(() => {
    setUnreadCount(0);
    setRecent([]);
    setRecentLoading(loadRecent);
    setRecentError(null);
    setMarkingAll(false);
    abortAll();
  }, [abortAll, loadRecent]);

  useEffect(() => {
<<<<<<< Updated upstream
    void (async () => {
      reset();
      await refreshUnread();
      await refreshRecent();
    })();
=======
    reset();
    void refreshUnread();
    void refreshRecent();
>>>>>>> Stashed changes
    return abortAll;
  }, [accountId, abortAll, refreshRecent, reset, refreshUnread]);

  useEffect(() => {
<<<<<<< Updated upstream
    if (!poll) return;
=======
>>>>>>> Stashed changes
    const refreshWhenVisible = () => {
      if (document.visibilityState === "visible") void refreshUnread();
    };
    const interval = window.setInterval(() => {
      if (document.visibilityState === "visible") void refreshUnread();
    }, POLL_INTERVAL_MS);
    window.addEventListener("focus", refreshWhenVisible);
    document.addEventListener("visibilitychange", refreshWhenVisible);
    return () => {
      window.clearInterval(interval);
      window.removeEventListener("focus", refreshWhenVisible);
      document.removeEventListener("visibilitychange", refreshWhenVisible);
    };
<<<<<<< Updated upstream
  }, [poll, refreshUnread]);
=======
  }, [refreshUnread]);
>>>>>>> Stashed changes

  // Logout and account switches clear module-level per-user state immediately.
  useEffect(() => registerPerUserCleanup(reset), [reset]);

  const decrementUnread = useCallback(() => {
    setUnreadCount((count) => Math.max(0, count - 1));
  }, []);

  const resetUnread = useCallback(() => setUnreadCount(0), []);

  const resync = useCallback(() => {
    void refreshUnread();
    void refreshRecent();
  }, [refreshRecent, refreshUnread]);

  const markRead = useCallback(async (notification: InAppNotification) => {
    if (notification.readAt !== null || pendingIds.current.has(notification.id)) return;
    pendingIds.current.add(notification.id);
    const now = new Date().toISOString();
    setRecent((items) => items.map((item) =>
      item.id === notification.id && item.readAt === null ? { ...item, readAt: now } : item));
    decrementUnread();

    const controller = new AbortController();
    const release = track(controller);
    try {
      await markNotificationRead(notification.id, controller.signal);
    } catch (error) {
      if (!controller.signal.aborted) {
        setRecentError(messageOf(error));
        resync();
      }
    } finally {
      pendingIds.current.delete(notification.id);
      release();
    }
  }, [decrementUnread, resync, track]);

  const markAllRead = useCallback(async () => {
<<<<<<< Updated upstream
    if (markingAllRef.current || (unreadCount <= 0 && !recent.some((item) => item.readAt === null))) return;
=======
    if (markingAllRef.current || unreadCount <= 0) return;
>>>>>>> Stashed changes
    markingAllRef.current = true;
    setMarkingAll(true);
    const snapshot = recent;
    const now = new Date().toISOString();
    setRecent((items) => items.map((item) => item.readAt === null ? { ...item, readAt: now } : item));
    resetUnread();

    const controller = new AbortController();
    const release = track(controller);
    try {
      await markAllNotificationsRead(controller.signal);
    } catch (error) {
      if (!controller.signal.aborted) {
        setRecent(snapshot);
        setRecentError(messageOf(error));
        resync();
      }
    } finally {
      markingAllRef.current = false;
      setMarkingAll(false);
      release();
    }
  }, [recent, resync, resetUnread, track, unreadCount]);

  const refreshAll = useCallback(() => {
    void refreshUnread();
    void refreshRecent();
  }, [refreshRecent, refreshUnread]);

  return {
    unreadCount,
    recent,
    recentLoading,
    recentError,
    markingAll,
    refreshUnread,
    refreshRecent,
    refreshAll,
    markRead,
    markAllRead,
    decrementUnread,
    resetUnread,
  };
}
