"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useRef, useState, type ComponentType } from "react";
import { AnimatePresence, motion, useReducedMotion } from "motion/react";
import { IconAlert, IconChevronLeft, IconCompass, IconCreditCard, IconSearch, IconSend, IconTicket, IconUser, IconX } from "@/components/icons";
import { useSession } from "@/lib/auth";
import { MOTION_DURATION, MOTION_EASE } from "@/lib/motion/config";
import { isSameAccount, messagesForAccount, sendSupportMessage, supportErrorMessage } from "@/lib/support-chat";

type ChatMessage = {
  role: "user" | "assistant";
  text: string;
  accountId: number | null;
  isError?: boolean;
  retryText?: string;
};

const PANEL_ID = "support-chat-panel";

const SUGGESTIONS: Array<{
  label: string;
  prompt: string;
  description: string;
  Icon: ComponentType<{ className?: string }>;
}> = [
  { label: "Find a tour", prompt: "I'd like help finding a tour.", description: "Routes & dates", Icon: IconSearch },
  { label: "Check my booking", prompt: "Can you help me check my booking?", description: "Status & seats", Icon: IconTicket },
  { label: "Payment & refunds", prompt: "I have a question about payment or a refund.", description: "Charges & refunds", Icon: IconCreditCard },
  { label: "Help with my account", prompt: "I need help with my account.", description: "Sign-in & profile", Icon: IconUser },
];

function AssistantAvatar({ className = "h-7 w-7" }: { className?: string }) {
  return (
    <span
      aria-hidden="true"
      className={`flex shrink-0 items-center justify-center rounded-full bg-forest text-white ${className}`}
    >
      <IconCompass className="h-4 w-4" />
    </span>
  );
}

function TypingIndicator() {
  return (
    <div className="flex items-end gap-2" role="status" aria-label="Support is typing">
      <AssistantAvatar />
      <p className="flex items-center gap-1.5 rounded-xl rounded-tl-[3px] border border-line/80 bg-white/85 px-3.5 py-3 shadow-sm">
        {[0, 150, 300].map((delay) => (
          <span
            key={delay}
            aria-hidden="true"
            style={{ animationDelay: `${delay}ms` }}
            className="h-1.5 w-1.5 rounded-full bg-muted motion-safe:animate-bounce"
          />
        ))}
        <span className="sr-only">Support is typing…</span>
      </p>
    </div>
  );
}

export function SupportChat() {
  const reduce = useReducedMotion();
  const session = useSession();
  const accountId = session?.account.id ?? null;
  const accountIdRef = useRef<number | null>(accountId);
  accountIdRef.current = accountId;

  const pathname = usePathname();
  const isHome = pathname === "/";
  const [atHero, setAtHero] = useState(isHome);
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [input, setInput] = useState("");
  const [pending, setPending] = useState(false);
  const pendingRef = useRef(false);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const launcherRef = useRef<HTMLButtonElement>(null);
  const closeRef = useRef<HTMLButtonElement>(null);
  const wasOpenRef = useRef(false);

  // The homepage hero owns the first screen; keep the launcher out of the
  // photograph until the hero has scrolled away. Hover or focus still peeks it.
  useEffect(() => {
    if (!isHome) {
      setAtHero(false);
      return;
    }
    const hero = document.querySelector(".home-hero");
    if (!hero) {
      setAtHero(false);
      return;
    }
    const update = () => {
      const rect = hero.getBoundingClientRect();
      setAtHero(rect.bottom > 0 && rect.top < window.innerHeight);
    };
    update();
    const observer = new IntersectionObserver(
      ([entry]) => setAtHero(entry.isIntersecting),
      { threshold: 0 },
    );
    observer.observe(hero);
    return () => observer.disconnect();
  }, [isHome]);

  useEffect(() => {
    setMessages([]);
    setInput("");
    setPending(false);
    pendingRef.current = false;
    setOpen(false);
  }, [accountId]);

  // The launcher is visibility:hidden while open, so returning focus must
  // wait until the closed state has rendered it visible again.
  useEffect(() => {
    if (!open && wasOpenRef.current) {
      launcherRef.current?.focus();
    }
    wasOpenRef.current = open;
  }, [open]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setOpen(false);
        launcherRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [open]);

  const isSignedOut = session === null;

  // Focus the composer on open for pointer/keyboard users; on touch devices
  // autofocus would pop the keyboard before the customer can read the welcome.
  useEffect(() => {
    if (!open) return;
    if (window.matchMedia("(pointer: fine)").matches) {
      inputRef.current?.focus();
    }
  }, [open, isSignedOut]);

  const visibleMessages = messagesForAccount(messages, accountId);
  const firstAssistantIndex = visibleMessages.findIndex((message) => message.role === "assistant");

  useEffect(() => {
    const el = scrollRef.current;
    if (!el || !open) return;
    el.scrollTo({ top: el.scrollHeight, behavior: reduce ? "auto" : "smooth" });
  }, [open, pending, visibleMessages.length, reduce]);

  function resizeTextarea() {
    const el = inputRef.current;
    if (!el) return;
    el.style.height = "auto";
    el.style.height = `${Math.min(el.scrollHeight, 120)}px`;
  }

  function setPendingBoth(value: boolean) {
    pendingRef.current = value;
    setPending(value);
  }

  async function deliver(text: string, submittedAccountId: number | null) {
    setPendingBoth(true);
    try {
      const response = await sendSupportMessage(text, submittedAccountId);
      if (!isSameAccount(accountIdRef.current, submittedAccountId)) return;
      setMessages((previous) => [
        ...previous,
        { role: "assistant", text: response.answer, accountId: submittedAccountId },
      ]);
    } catch (error) {
      if (!isSameAccount(accountIdRef.current, submittedAccountId)) return;
      setMessages((previous) => [
        ...previous,
        {
          role: "assistant",
          text: supportErrorMessage(error),
          accountId: submittedAccountId,
          isError: true,
          retryText: text,
        },
      ]);
    } finally {
      if (isSameAccount(accountIdRef.current, submittedAccountId)) setPendingBoth(false);
    }
  }

  async function sendMessage(rawText: string) {
    const text = rawText.trim();
    if (!text || pendingRef.current) return;
    const submittedAccountId = accountIdRef.current;
    setMessages((previous) => [
      ...previous,
      { role: "user", text, accountId: submittedAccountId },
    ]);
    setInput("");
    requestAnimationFrame(resizeTextarea);
    await deliver(text, submittedAccountId);
  }

  async function retryMessage(text: string) {
    if (pendingRef.current) return;
    await deliver(text, accountIdRef.current);
  }

  function handleSubmit(event: React.FormEvent) {
    event.preventDefault();
    void sendMessage(input);
  }

  const isEmpty = visibleMessages.length === 0;
  const showSuggestions = session !== null && isEmpty && !pending;

  return (
    <>
      <button
        ref={launcherRef}
        type="button"
        data-open={open}
        data-at-hero={atHero ? "true" : undefined}
        aria-expanded={open}
        aria-controls={PANEL_ID}
        aria-label={open ? "Close travel companion chat" : "Open travel companion chat"}
        onClick={() => setOpen((value) => !value)}
        className="companion-peek group fixed bottom-0 right-3 z-50 flex h-[88px] w-[196px] items-start print:hidden rounded-t-xl bg-forest px-4 pt-5 text-white shadow-[0_-8px_20px_rgba(6,24,19,0.35)] ring-1 ring-white/15 hover:bg-forest-deep focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-terracotta sm:right-5 sm:h-[96px] sm:w-[224px] sm:px-5"
      >
        <span aria-hidden="true" className="pointer-events-none absolute inset-x-[6px] top-[6px] bottom-0 rounded-t-[7px] border border-b-0 border-dashed border-white/30" />
        <span className="relative z-10 flex w-full items-center gap-3">
          <span aria-hidden="true" className="flex shrink-0">
            <IconCompass className="h-6 w-6 text-white/85" />
          </span>
          <span className="min-w-0 flex-1 text-left leading-none">
            <span className="block whitespace-nowrap text-[10px] font-semibold tracking-[0.2em] sm:text-[11px]">COMPANION</span>
            <span className="mt-1.5 block whitespace-nowrap text-[7px] font-medium uppercase tracking-[0.12em] text-white/55 sm:text-[8px] sm:tracking-[0.16em]">Your travel journal</span>
          </span>
          <IconChevronLeft
            aria-hidden="true"
            className={`h-3.5 w-3.5 shrink-0 text-white/70 transition-transform duration-300 motion-reduce:transition-none ${open ? "-rotate-90" : "rotate-90 group-hover:-translate-y-0.5"}`}
          />
        </span>
      </button>

      <AnimatePresence>
        {open ? (
          <motion.section
            key={PANEL_ID}
            initial={reduce ? false : { opacity: 0, y: 72, clipPath: "inset(100% 0% 0% 0%)" }}
            animate={{ opacity: 1, y: 0, clipPath: "inset(0% 0% 0% 0%)" }}
            exit={
              reduce
                ? undefined
                : {
                    opacity: 0,
                    y: 56,
                    clipPath: "inset(100% 0% 0% 0%)",
                    transition: { duration: MOTION_DURATION.normal, ease: MOTION_EASE },
                  }
            }
            transition={{ duration: MOTION_DURATION.editorial, ease: MOTION_EASE }}
            id={PANEL_ID}
            role="dialog"
            aria-label="Travel companion chat"
            className="fixed inset-x-3 bottom-3 z-50 flex h-[min(36rem,calc(100dvh-4.5rem))] print:hidden origin-bottom flex-col overflow-hidden rounded-t-[1.25rem] rounded-b-lg border border-forest/25 bg-ivory text-charcoal shadow-panel ring-1 ring-forest/10 sm:inset-x-auto sm:bottom-5 sm:left-auto sm:right-5 sm:h-[min(32rem,calc(100dvh-4.5rem))] sm:w-[min(24rem,calc(100vw-2.5rem))]"
          >
            <div className="relative flex items-center gap-3 overflow-hidden bg-forest-deep px-4 pb-[13px] pt-[11px] text-white">
              <svg
                aria-hidden="true"
                viewBox="0 0 200 120"
                className="pointer-events-none absolute -right-6 -top-10 w-36 text-white/10"
                fill="none"
                stroke="currentColor"
              >
                <path d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
                <path transform="translate(101 75) scale(0.72) translate(-101 -75)" d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
                <path transform="translate(101 75) scale(0.44) translate(-101 -75)" d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
              </svg>
              <span className="relative shrink-0" aria-hidden="true">
                <span className="flex h-10 w-10 items-center justify-center rounded-full bg-white/15 ring-1 ring-white/25">
                  <IconCompass className="h-5 w-5" />
                </span>
                <span className="absolute -bottom-0.5 -right-0.5 h-3 w-3 rounded-full bg-emerald-300 ring-2 ring-forest" />
              </span>
              <div className="relative min-w-0 flex-1">
                <p className="text-[9px] font-semibold uppercase tracking-[0.22em] text-sage">Here to help</p>
                <p className="mt-0.5 font-display text-[17px] font-semibold leading-tight">Travel Companion</p>
                <p className="truncate text-xs text-white/75">Your personal guide to the journey</p>
              </div>
              <button
                ref={closeRef}
                type="button"
                onClick={() => {
                  setOpen(false);
                  launcherRef.current?.focus();
                }}
                aria-label="Close chat"
                className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white transition hover:bg-white/15 active:scale-95 motion-reduce:active:scale-100"
              >
                <IconX className="h-5 w-5" />
              </button>
            </div>

            <div
              ref={scrollRef}
              role="log"
              aria-live="polite"
              aria-label="Conversation"
              aria-busy={pending}
              data-lenis-prevent
              className="support-scroll min-h-0 flex-1 space-y-3 overflow-y-auto px-4 pb-4 pt-3 [overscroll-behavior:contain]"
            >
              {isEmpty ? (
                <div className="flex items-end gap-2">
                  <AssistantAvatar />
                  <div className="max-w-[82%] rounded-xl rounded-tl-[3px] border border-line/80 bg-white/85 px-3.5 py-2.5 text-sm leading-relaxed text-charcoal shadow-sm">
                    <p className="mb-1 text-[9px] font-semibold uppercase tracking-[0.2em] text-terracotta">Field note · Nº 1</p>
                    <p className="font-medium">Hi there — how can we help?</p>
                    <p className="mt-1 text-muted">
                      Ask about a tour, your booking, payment or a refund. We usually reply
                      within minutes.
                    </p>
                  </div>
                </div>
              ) : null}

              {showSuggestions ? (
                <div className="grid grid-cols-2 gap-2 pt-1" aria-label="Suggested questions">
                  {SUGGESTIONS.map((suggestion, index) => (
                    <motion.button
                      key={suggestion.label}
                      type="button"
                      onClick={() => void sendMessage(suggestion.prompt)}
                      initial={reduce ? false : { opacity: 0, y: 8 }}
                      animate={{ opacity: 1, y: 0 }}
                      transition={{
                        duration: MOTION_DURATION.fast,
                        ease: MOTION_EASE,
                        delay: reduce ? 0 : 0.15 + index * 0.06,
                      }}
                      className="group flex min-h-12 flex-col items-start justify-center gap-0.5 rounded-lg border border-line bg-white/80 px-3 py-2.5 text-left shadow-sm transition-colors hover:border-forest/40 hover:bg-sage/20 active:scale-[0.98] motion-reduce:active:scale-100"
                    >
                      <span className="flex items-center gap-1.5 text-[13px] font-semibold text-forest-deep">
                        <suggestion.Icon className="h-4 w-4 shrink-0 text-forest" />
                        {suggestion.label}
                      </span>
                      <span className="text-[11px] leading-snug text-muted">{suggestion.description}</span>
                    </motion.button>
                  ))}
                </div>
              ) : null}

              {visibleMessages.map((message, index) =>
                message.role === "user" ? (
                  <motion.div
                    key={`${index}-user-${message.text}`}
                    initial={reduce ? false : { opacity: 0, y: 8 }}
                    animate={{ opacity: 1, y: 0 }}
                    transition={{ duration: MOTION_DURATION.fast, ease: MOTION_EASE }}
                    className="flex justify-end"
                  >
                    <p className="max-w-[82%] whitespace-pre-wrap break-words rounded-xl rounded-br-[3px] bg-forest px-3.5 py-2.5 text-sm leading-relaxed text-white shadow-sm">
                      {message.text}
                    </p>
                  </motion.div>
                ) : (
                  <motion.div
                    key={`${index}-assistant-${message.text}`}
                    initial={reduce ? false : { opacity: 0, y: 8 }}
                    animate={{ opacity: 1, y: 0 }}
                    transition={{ duration: MOTION_DURATION.fast, ease: MOTION_EASE }}
                    className="flex items-end gap-2"
                  >
                    <AssistantAvatar />
                    <div className="max-w-[82%]">
                      {index === firstAssistantIndex && !message.isError ? (
                        <p className="mb-1 text-[9px] font-semibold uppercase tracking-[0.18em] text-terracotta">Travel Companion</p>
                      ) : null}
                      <p
                        className={
                          message.isError
                            ? "whitespace-pre-wrap break-words rounded-xl rounded-tl-[3px] border border-terracotta/40 bg-terracotta/10 px-3.5 py-2.5 text-sm leading-relaxed text-charcoal shadow-sm"
                            : "whitespace-pre-wrap break-words rounded-xl rounded-tl-[3px] border border-line/80 bg-white/85 px-3.5 py-2.5 text-sm leading-relaxed text-charcoal shadow-sm"
                        }
                      >
                        {message.isError ? (
                          <span className="mb-1 flex items-center gap-1.5 font-medium text-forest-deep">
                            <IconAlert className="h-4 w-4 shrink-0 text-terracotta" />
                            Couldn’t send that
                          </span>
                        ) : null}
                        {message.text}
                      </p>
                      {message.isError && message.retryText ? (
                        <button
                          type="button"
                          disabled={pending}
                          onClick={() => void retryMessage(message.retryText as string)}
                          className="mt-1.5 flex min-h-10 items-center rounded-full border border-forest/30 bg-white px-3.5 text-[13px] font-medium text-forest transition hover:bg-forest hover:text-white active:scale-[0.97] disabled:cursor-not-allowed disabled:opacity-50 motion-reduce:active:scale-100"
                        >
                          Try again
                        </button>
                      ) : null}
                    </div>
                  </motion.div>
                ),
              )}

              {pending ? <TypingIndicator /> : null}
            </div>

            {session !== null ? (
              <form
                onSubmit={handleSubmit}
                className="border-t border-forest/15 bg-white/60 p-3 [padding-bottom:max(0.75rem,env(safe-area-inset-bottom))]"
              >
                <div className="flex items-end gap-2">
                  <textarea
                    ref={inputRef}
                    value={input}
                    onChange={(event) => {
                      setInput(event.target.value);
                      resizeTextarea();
                    }}
                    onKeyDown={(event) => {
                      if (event.key === "Enter" && !event.shiftKey) {
                        event.preventDefault();
                        void sendMessage(input);
                      }
                    }}
                    maxLength={2000}
                    aria-label="Message your travel companion"
                    placeholder="Write a note to your travel companion…"
                    rows={1}
                    className="max-h-[7.5rem] w-full resize-none overflow-y-auto rounded-xl border border-line/80 bg-white px-3.5 py-2.5 text-sm leading-relaxed text-charcoal outline-none transition field-sizing-content placeholder:text-muted/70 focus:border-forest focus:bg-white focus:ring-2 focus:ring-forest/15"
                  />
                  <button
                    type="submit"
                    disabled={pending || !input.trim()}
                    aria-label="Send message"
                    className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-forest text-white shadow-sm transition hover:bg-forest-deep active:scale-95 disabled:cursor-not-allowed disabled:bg-forest/40 disabled:opacity-60 motion-reduce:active:scale-100"
                  >
                    {pending ? (
                      <svg
                        viewBox="0 0 24 24"
                        fill="none"
                        aria-hidden="true"
                        className="h-5 w-5 motion-safe:animate-spin"
                      >
                        <circle cx="12" cy="12" r="9" stroke="currentColor" strokeOpacity="0.25" strokeWidth="2.5" />
                        <path d="M21 12a9 9 0 0 0-9-9" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
                      </svg>
                    ) : (
                      <IconSend className="h-5 w-5" />
                    )}
                  </button>
                </div>
                <div className="mt-2 flex items-center justify-between gap-3 px-1 text-[11px] leading-tight text-muted">
                  <p className="hidden sm:block">Enter to send · Shift + Enter for a new line</p>
                  <p className="sm:hidden">Tap send when you’re ready</p>
                  {input.length > 1500 ? (
                    <p aria-live="polite">{input.length}/2000</p>
                  ) : null}
                </div>
              </form>
            ) : (
              <div className="border-t border-forest/15 bg-white/60 p-4 [padding-bottom:max(1rem,env(safe-area-inset-bottom))]">
                <p className="text-sm font-medium text-charcoal">Sign in to chat with support</p>
                <p className="mt-1 text-sm leading-relaxed text-muted">
                  Signed-in customers get faster help with bookings and payments.
                </p>
                <Link
                  href="/login"
                  className="btn-primary mt-3 flex min-h-12 w-full items-center justify-center rounded-xl px-5 py-3 text-sm font-medium"
                >
                  Sign in
                </Link>
                <p className="mt-3 text-center text-sm text-muted">
                  New here?{" "}
                  <Link
                    href="/register"
                    className="font-medium text-forest underline underline-offset-2 hover:text-forest-deep"
                  >
                    Create an account
                  </Link>
                </p>
              </div>
            )}
          </motion.section>
        ) : null}
      </AnimatePresence>
    </>
  );
}
