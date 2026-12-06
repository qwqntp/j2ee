"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { AnimatePresence, motion, useReducedMotion } from "motion/react";
import { useSession } from "@/lib/auth";
import { MOTION_DURATION, MOTION_EASE } from "@/lib/motion/config";
import { isSameAccount, messagesForAccount, sendSupportMessage, supportErrorMessage } from "@/lib/support-chat";

type ChatMessage = {
  role: "user" | "assistant";
  text: string;
  accountId: number | null;
};

const PANEL_ID = "support-chat-panel";

export function SupportChat() {
  const reduce = useReducedMotion();
  const session = useSession();
  const accountId = session?.account.id ?? null;
  const accountIdRef = useRef<number | null>(accountId);
  accountIdRef.current = accountId;

  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [input, setInput] = useState("");
  const [pending, setPending] = useState(false);
  const inputRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    setMessages([]);
    setInput("");
    setPending(false);
    setOpen(false);
  }, [accountId]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [open]);

  useEffect(() => {
    if (open) inputRef.current?.focus();
  }, [open]);

  async function sendMessage() {
    const text = input.trim();
    if (!text || pending) return;
    const submittedAccountId = accountIdRef.current;
    setMessages((previous) => [
      ...previous,
      { role: "user", text, accountId: submittedAccountId },
    ]);
    setInput("");
    setPending(true);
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
        { role: "assistant", text: supportErrorMessage(error), accountId: submittedAccountId },
      ]);
    } finally {
      if (isSameAccount(accountIdRef.current, submittedAccountId)) setPending(false);
    }
  }

  const visibleMessages = messagesForAccount(messages, accountId);

  return (
    <>
      <button
        type="button"
        aria-expanded={open}
        aria-controls={PANEL_ID}
        aria-label="Customer support chat"
        onClick={() => setOpen((value) => !value)}
        className="fixed bottom-5 right-5 z-50 rounded-full bg-forest px-5 py-3 text-sm font-medium text-white shadow-panel transition-colors hover:bg-forest-deep"
      >
        Support
      </button>
      <AnimatePresence>
        {open ? (
          <motion.section
            key={PANEL_ID}
            initial={reduce ? false : { opacity: 0, y: 16, scale: 0.98 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={reduce ? undefined : { opacity: 0, y: 12, scale: 0.98 }}
            transition={{ duration: MOTION_DURATION.fast, ease: MOTION_EASE }}
            id={PANEL_ID}
            role="dialog"
            aria-label="Customer support chat"
            className="fixed bottom-24 right-5 z-50 flex max-h-[32rem] w-[min(24rem,calc(100vw-2.5rem))] flex-col overflow-hidden rounded-2xl border border-line bg-ivory text-charcoal shadow-panel"
          >
          <div className="flex items-center justify-between bg-forest px-4 py-3 text-white">
            <p className="text-sm font-medium">Customer support</p>
            <button
              type="button"
              onClick={() => setOpen(false)}
              className="rounded-[3px] border border-white/40 px-3 py-1 text-sm transition-colors hover:bg-white/10"
            >
              Close
            </button>
          </div>

          <div aria-live="polite" data-lenis-prevent className="flex-1 space-y-3 overflow-y-auto px-4 py-4">
            {visibleMessages.length === 0 && !pending ? (
              <p className="text-sm text-muted">
                Ask us about tours, bookings, or your account.
              </p>
            ) : null}
            {visibleMessages.map((message, index) => (
              <div
                key={index}
                className={message.role === "user" ? "flex justify-end" : "flex justify-start"}
              >
                <p
                  className={
                    message.role === "user"
                      ? "max-w-[85%] whitespace-pre-wrap break-words rounded-2xl bg-forest px-3 py-2 text-sm text-white"
                      : "max-w-[85%] whitespace-pre-wrap break-words rounded-2xl border border-line bg-white px-3 py-2 text-sm text-charcoal"
                  }
                >
                  {message.text}
                </p>
              </div>
            ))}
            {pending ? <p className="text-sm text-muted">Thinking...</p> : null}
          </div>

          {session !== null ? (
            <form
              onSubmit={(event) => {
                event.preventDefault();
                void sendMessage();
              }}
              className="flex items-end gap-2 border-t border-line p-3"
            >
              <textarea
                ref={inputRef}
                value={input}
                onChange={(event) => setInput(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === "Enter" && !event.shiftKey) {
                    event.preventDefault();
                    void sendMessage();
                  }
                }}
                maxLength={2000}
                aria-label="Message"
                placeholder="Ask about tours, bookings..."
                rows={3}
                className="w-full resize-none rounded-[3px] border border-line bg-white px-3 py-2 text-sm text-charcoal outline-none transition placeholder:text-muted/60 focus:border-forest focus:ring-1 focus:ring-forest/20"
              />
              <button
                type="submit"
                disabled={pending || !input.trim()}
                className="rounded-[3px] bg-forest px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-forest-deep disabled:cursor-not-allowed disabled:opacity-60"
              >
                Send
              </button>
            </form>
          ) : (
            <p className="border-t border-line px-4 py-4 text-sm text-muted">
              <Link href="/login" className="font-medium text-forest underline underline-offset-2">
                Sign in
              </Link>{" "}
              to use support chat.
            </p>
          )}
          </motion.section>
        ) : null}
      </AnimatePresence>
    </>
  );
}
