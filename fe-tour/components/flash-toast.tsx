"use client";

import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { dismissFlash, useFlash, type FlashMessage } from "@/lib/flash";
import { toastHostTarget } from "@/lib/toast-host";

const icons = { success: "✓", error: "!", warning: "!", info: "i" };
const durations = { success: 4000, error: 8000, warning: 7000, info: 5000 };

function Toast({ flash }: { flash: FlashMessage }) {
  const variant = flash.variant ?? "success";
  const duration = durations[variant];
  const remaining = useRef(duration);
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const [exiting, setExiting] = useState(false);
  const paused = hovered || focused;

  useEffect(() => {
    if (paused || exiting) return;
    const started = performance.now();
    const timer = window.setTimeout(() => setExiting(true), remaining.current);
    return () => {
      window.clearTimeout(timer);
      remaining.current = Math.max(0, remaining.current - (performance.now() - started));
    };
  }, [paused, exiting]);

  useEffect(() => {
    if (!exiting) return;
    const timer = window.setTimeout(() => dismissFlash(flash.id), 250);
    return () => window.clearTimeout(timer);
  }, [exiting, flash.id]);

  return (
    <div
      className={`site-toast site-toast--${variant}${exiting ? " site-toast--exit" : ""}`}
      role={variant === "error" ? "alert" : "status"}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      onFocus={() => setFocused(true)}
      onBlur={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setFocused(false); }}
    >
      <span className="site-toast__icon" aria-hidden="true">{icons[variant]}</span>
      <div className="site-toast__content">
        <p>{flash.message}</p>
        {flash.description && <p className="site-toast__description">{flash.description}</p>}
      </div>
      <button type="button" className="site-toast__dismiss" aria-label="Dismiss notification" onClick={() => setExiting(true)}>×</button>
      <span className="site-toast__track" aria-hidden="true">
        <span className="site-toast__progress" style={{ animationDuration: `${duration}ms`, animationPlayState: paused ? "paused" : "running" }} />
      </span>
    </div>
  );
}

export function FlashToast() {
  const flashes = useFlash();
  const [host, setHost] = useState<HTMLDivElement | null>(null);
  const attach = useCallback((node: HTMLSpanElement | null) => {
    if (node) setHost(document.createElement("div"));
  }, []);

  useLayoutEffect(() => {
    if (!host) return;
    const place = () => {
      const target = toastHostTarget(document);
      if (host.parentElement !== target) target.appendChild(host);
    };
    place();
    const observer = new MutationObserver(place);
    observer.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ["open"] });
    return () => {
      observer.disconnect();
      host.remove();
    };
  }, [host]);

  return (
    <>
      <span ref={attach} hidden />
      {host && createPortal(
        <div className="site-toast-stack" aria-label="Notifications">
          {flashes.map((flash) => <Toast key={flash.id} flash={flash} />)}
        </div>,
        host,
      )}
    </>
  );
}
