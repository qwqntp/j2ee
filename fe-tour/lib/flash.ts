"use client";

import { useSyncExternalStore } from "react";
import type { StorageLike } from "./session";

export type FlashMessage = {
  id: number;
  message: string;
  variant?: FlashVariant;
  description?: string;
};
export type FlashVariant = "success" | "error" | "warning" | "info";
type FlashOptions = { variant?: FlashVariant; description?: string };

export type FlashStore = {
  getSnapshot(): FlashMessage | null;
  getAll(): FlashMessage[];
  subscribe(listener: () => void): () => void;
  publish(message: string, options?: FlashOptions): void;
  dismiss(id?: number): void;
};

const FLASH_KEY = "tour_flash";

export function createFlashStore(storage: StorageLike): FlashStore {
  const listeners = new Set<() => void>();
  let cached: FlashMessage[] | undefined;
  let nextId = Date.now();

  function read(): FlashMessage[] {
    try {
      const raw = storage.getItem(FLASH_KEY);
      if (!raw) return [];
      const value: unknown = JSON.parse(raw);
      return Array.isArray(value) ? value : value && typeof value === "object" ? [value as FlashMessage] : [];
    } catch {
      return [];
    }
  }

  function notify(): void {
    for (const listener of listeners) listener();
  }

  return {
    getSnapshot() {
      return this.getAll().at(-1) ?? null;
    },
    getAll() {
      if (cached === undefined) {
        cached = read();
      }
      return cached;
    },
    subscribe(listener) {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
    publish(message, options) {
      const flash: FlashMessage = { id: ++nextId, message, ...options };
      cached = [...this.getAll(), flash];
      try {
        storage.setItem(FLASH_KEY, JSON.stringify(cached));
      } catch {
        // Private mode can reject storage; the in-page store still has the message.
      }
      notify();
    },
    dismiss(id) {
      cached = id === undefined ? [] : this.getAll().filter((flash) => flash.id !== id);
      try {
        if (cached.length) storage.setItem(FLASH_KEY, JSON.stringify(cached));
        else storage.removeItem(FLASH_KEY);
      } catch {
        // Nothing to clean up when storage is unavailable.
      }
      notify();
    },
  };
}

let browserFlash: FlashStore | null = null;

function getBrowserFlash(): FlashStore {
  if (!browserFlash) {
    browserFlash = createFlashStore(window.sessionStorage);
  }
  return browserFlash;
}

export function publishFlash(message: string, options?: FlashOptions): void {
  if (typeof window === "undefined") return;
  getBrowserFlash().publish(message, options);
}

export function dismissFlash(id?: number): void {
  if (typeof window === "undefined") return;
  getBrowserFlash().dismiss(id);
}

function subscribeToFlash(listener: () => void): () => void {
  return getBrowserFlash().subscribe(listener);
}

function getFlashSnapshot(): FlashMessage[] {
  return getBrowserFlash().getAll();
}

const EMPTY: FlashMessage[] = [];
function getServerFlashSnapshot(): FlashMessage[] { return EMPTY; }

export function useFlash(): FlashMessage[] {
  return useSyncExternalStore(subscribeToFlash, getFlashSnapshot, getServerFlashSnapshot);
}
