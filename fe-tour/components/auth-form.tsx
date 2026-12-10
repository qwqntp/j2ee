"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { motion, useReducedMotion } from "motion/react";
import { ApiError } from "@/lib/api";
import { signIn, signUp } from "@/lib/auth";
import { publishFlash } from "@/lib/flash";
import { MOTION_DURATION, MOTION_EASE } from "@/lib/motion/config";
import { loginDestination } from "@/lib/admin-permissions";
import { resolveGoogleClientId } from "@/lib/google-signin";
import { GoogleSignInButton } from "./google-signin-button";
import { IconArrowRight, IconEye, IconEyeOff } from "./icons";

type Props = { mode: "login" | "register" };

const GOOGLE_ENABLED =
  resolveGoogleClientId(process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID) !== null;

const LABEL_CLASS =
  "text-[11px] font-semibold uppercase tracking-[0.18em] text-charcoal";

export function AuthForm({ mode }: Props) {
  const reduce = useReducedMotion();
  const router = useRouter();
  const params = useSearchParams();
  const next = params.get("next") || "/tours";
  const [error, setError] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const isRegister = mode === "register";

  async function onSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setPending(true);

    const data = new FormData(event.currentTarget);
    try {
      const session = isRegister
        ? await signUp({
            username: String(data.get("username") ?? ""),
            password: String(data.get("password") ?? ""),
            email: String(data.get("email") ?? ""),
          })
        : await signIn({
            username: String(data.get("username") ?? ""),
            password: String(data.get("password") ?? ""),
          });

      if (session) {
        publishFlash(
          isRegister
            ? `Account created — welcome, ${session.account.username}!`
            : `Welcome back, ${session.account.username}!`,
        );
        router.push(loginDestination(session.account.roleName, next));
      } else if (isRegister) {
        // No session was issued because email verification is required; land on the
        // verification flow instead of a session that cannot be used yet.
        publishFlash("Account created — check your email for the verification link.");
        router.push("/verify-email");
      }
      router.refresh();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Could not reach the booking service.");
    } finally {
      setPending(false);
    }
  }

  const fieldMotion = (index: number) => ({
    initial: reduce ? false : { opacity: 0, y: 14 },
    animate: { opacity: 1, y: 0 },
    transition: {
      duration: MOTION_DURATION.normal,
      ease: MOTION_EASE,
      delay: reduce ? 0 : 0.3 + index * 0.09,
    },
  });

  return (
    <div className="relative mx-auto w-full max-w-6xl overflow-x-clip">
      <svg
        aria-hidden="true"
        viewBox="0 0 480 330"
        className="pointer-events-none absolute -right-40 -top-24 hidden w-[32rem] text-sage/30 md:block"
        fill="none"
        stroke="currentColor"
        strokeWidth="1"
      >
        <path d="M240 28 C318 34 388 92 392 168 C396 244 322 304 238 302 C154 300 84 242 86 166 C88 92 162 22 240 28Z" />
        <path
          transform="translate(240 165) scale(0.78) translate(-240 -165)"
          d="M240 28 C318 34 388 92 392 168 C396 244 322 304 238 302 C154 300 84 242 86 166 C88 92 162 22 240 28Z"
        />
        <path
          transform="translate(240 165) scale(0.56) translate(-240 -165)"
          d="M240 28 C318 34 388 92 392 168 C396 244 322 304 238 302 C154 300 84 242 86 166 C88 92 162 22 240 28Z"
        />
        <path
          transform="translate(240 165) scale(0.34) translate(-240 -165)"
          d="M240 28 C318 34 388 92 392 168 C396 244 322 304 238 302 C154 300 84 242 86 166 C88 92 162 22 240 28Z"
        />
      </svg>

      <div className="relative flex items-baseline justify-between gap-4 border-b border-line pb-4">
        <p className="eyebrow text-forest">
          Hành Trình <span className="text-muted">— The Traveler&apos;s Folio</span>
        </p>
        <p className="eyebrow hidden text-muted sm:block">
          {isRegister ? "New folio · First entry" : "Chapter IX · Returning travellers"}
        </p>
      </div>

      <div className="relative mt-10 sm:mt-12 lg:grid lg:grid-cols-12 lg:gap-8">
        <div className="relative lg:col-span-7 lg:self-start">
          <motion.p
            initial={reduce ? false : { opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: MOTION_DURATION.normal, ease: MOTION_EASE }}
            className="eyebrow text-terracotta"
          >
            {isRegister ? "Create account" : "Welcome back"}
          </motion.p>
          <motion.h1
            initial={reduce ? false : { clipPath: "inset(-12% 100% -12% 0%)" }}
            animate={{ clipPath: "inset(-12% 0% -12% 0%)" }}
            transition={{ duration: MOTION_DURATION.cinematic, ease: MOTION_EASE }}
            className="mt-4 font-display text-[clamp(2.9rem,6.5vw,4.75rem)] leading-[1.02] tracking-tight text-forest-deep"
          >
            {isRegister ? "Begin your folio." : "The journey continues."}
          </motion.h1>
          <motion.p
            initial={reduce ? false : { opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{
              duration: MOTION_DURATION.normal,
              ease: MOTION_EASE,
              delay: reduce ? 0 : 0.35,
            }}
            className="mt-5 max-w-md text-base leading-7 text-muted"
          >
            {isRegister
              ? "An account lets you reserve seats and keep your bookings together."
              : "Use your account to reserve seats on a departure."}
          </motion.p>

          <motion.div
            aria-hidden="true"
            initial={reduce ? false : { opacity: 0, rotate: -16, scale: 1.15 }}
            animate={{ opacity: 0.85, rotate: -8, scale: 1 }}
            transition={{
              duration: MOTION_DURATION.editorial,
              ease: MOTION_EASE,
              delay: reduce ? 0 : 0.65,
            }}
            className="pointer-events-none absolute right-0 top-0 hidden h-24 w-24 rounded-full border border-terracotta/60 p-1 sm:grid"
          >
            <div className="flex flex-col items-center justify-center rounded-full border border-terracotta/40 text-center text-terracotta/80">
              <span className="font-display text-[11px] leading-tight">Hành Trình</span>
              <span className="mt-0.5 text-[7px] font-semibold uppercase tracking-[0.22em]">
                Vietnam
              </span>
            </div>
          </motion.div>
        </div>

        <div className="mt-6 lg:hidden" aria-hidden="true">
          <svg
            viewBox="0 0 1200 120"
            preserveAspectRatio="none"
            className="h-12 w-full sm:h-16"
            fill="none"
          >
            <motion.path
              d="M8 92 C 240 18, 480 116, 720 60 S 1040 22, 1192 48"
              stroke="var(--color-forest)"
              strokeWidth="1.5"
              vectorEffect="non-scaling-stroke"
              className="opacity-70"
              initial={reduce ? false : { pathLength: 0 }}
              animate={{ pathLength: 1 }}
              transition={{
                duration: 1.1,
                delay: reduce ? 0 : 0.35,
                ease: MOTION_EASE,
              }}
            />
            <motion.circle
              cx="8"
              cy="92"
              r="4"
              fill="var(--color-terracotta)"
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.3, delay: reduce ? 0 : 0.4 }}
            />
            <motion.circle
              cx="720"
              cy="60"
              r="4.5"
              fill="var(--color-ivory)"
              stroke="var(--color-forest)"
              strokeWidth="2"
              vectorEffect="non-scaling-stroke"
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.3, delay: reduce ? 0 : 1 }}
            />
            <motion.circle
              cx="1192"
              cy="48"
              r="4"
              fill="var(--color-forest)"
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.3, delay: reduce ? 0 : 1.35 }}
            />
          </svg>
        </div>

                <div className="pointer-events-none absolute inset-x-0 top-[43%] hidden lg:block" aria-hidden="true">
          <svg
            viewBox="0 0 640 200"
            className="aspect-[640/200] h-auto w-[54%]"
            fill="none"
          >
            <motion.path
              d="M8 132 C 170 58, 360 152, 470 106 S 600 80, 632 92"
              stroke="var(--color-forest)"
              strokeWidth="1.5"
              vectorEffect="non-scaling-stroke"
              className="opacity-70"
              initial={reduce ? false : { pathLength: 0 }}
              animate={{ pathLength: 1 }}
              transition={{
                duration: 1.1,
                delay: reduce ? 0 : 0.35,
                ease: MOTION_EASE,
              }}
            />
            <motion.path
              d="M24 108 C 90 74, 160 78, 210 92"
              stroke="var(--color-sage)"
              strokeWidth="2"
              strokeLinecap="round"
              strokeDasharray="0.1 7"
              vectorEffect="non-scaling-stroke"
              fill="none"
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 0.55 }}
              transition={{ duration: 0.4, delay: reduce ? 0 : 1.15 }}
            />
            <motion.g
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.35, delay: reduce ? 0 : 0.55 }}
            >
              <line x1="8" y1="142" x2="8" y2="150" stroke="var(--color-sage)" strokeWidth="1" opacity="0.7" />
              <text x="8" y="164" fontSize="10.5" letterSpacing="2.5" fontWeight="600" fill="var(--color-forest-deep)">01 · DEPARTURE</text>
              <text x="8" y="180" fontSize="8.5" letterSpacing="1.5" fill="var(--color-muted)">Begin here</text>
              <circle cx="8" cy="132" r="8" stroke="var(--color-terracotta)" strokeWidth="1" fill="none" opacity="0.55" />
              <circle cx="8" cy="132" r="3.5" fill="var(--color-terracotta)" />
            </motion.g>
            <motion.g
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.35, delay: reduce ? 0 : 0.95 }}
            >
              <line x1="259" y1="84" x2="259" y2="100" stroke="var(--color-sage)" strokeWidth="1" opacity="0.7" />
              <text x="259" y="66" textAnchor="middle" fontSize="10.5" letterSpacing="2.5" fontWeight="600" fill="var(--color-forest-deep)">02 · WAYPOINT</text>
              <text x="259" y="81" textAnchor="middle" fontSize="8.5" letterSpacing="1.5" fill="var(--color-muted)">Along the way</text>
              <circle cx="259" cy="109" r="4.5" fill="var(--color-ivory)" stroke="var(--color-sage)" strokeWidth="2" />
            </motion.g>
            <motion.g
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.35, delay: reduce ? 0 : 1.45 }}
            >
              <line x1="632" y1="101" x2="632" y2="114" stroke="var(--color-sage)" strokeWidth="1" opacity="0.7" />
              <text x="632" y="132" textAnchor="end" fontSize="10.5" letterSpacing="2.5" fontWeight="600" fill="var(--color-forest-deep)">03 · ARRIVAL</text>
              <text x="632" y="147" textAnchor="end" fontSize="8.5" letterSpacing="1.5" fill="var(--color-muted)">Destination</text>
              <circle cx="632" cy="92" r="9" stroke="var(--color-forest-deep)" strokeWidth="1" fill="none" opacity="0.45" />
              <circle cx="632" cy="92" r="4.5" fill="var(--color-forest-deep)" />
              <circle cx="632" cy="92" r="1.6" fill="var(--color-ivory)" />
            </motion.g>
            <motion.g
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.4, delay: reduce ? 0 : 1.6 }}
            >
              <circle cx="596" cy="36" r="15" stroke="var(--color-sage)" strokeWidth="1" fill="none" opacity="0.8" />
              <path d="M596 23 L599.5 36 L592.5 36 Z" fill="var(--color-forest)" opacity="0.65" />
              <path d="M596 49 L599.5 36 L592.5 36 Z" fill="var(--color-sage)" opacity="0.8" />
              <circle cx="596" cy="36" r="1.5" fill="var(--color-forest)" opacity="0.8" />
            </motion.g>
            <motion.g
              initial={reduce ? false : { opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.4, delay: reduce ? 0 : 1.7 }}
              stroke="var(--color-sage)"
              strokeWidth="1"
              opacity="0.55"
            >
              <path d="M18 10v16M10 18h16" />
              <path d="M614 168v16M606 176h16" />
            </motion.g>
          </svg>
        </div>

<div className="mt-8 lg:col-span-5 lg:col-start-8 lg:row-start-1 lg:mt-40">
          <form onSubmit={onSubmit} className="space-y-5">
            <motion.div {...fieldMotion(0)}>
              <label htmlFor="username" className={LABEL_CLASS}>
                Username
              </label>
              <input
                id="username"
                name="username"
                autoComplete="username"
                required
                minLength={3}
                maxLength={50}
                className="folio-field mt-2"
                placeholder="username"
              />
            </motion.div>

            {isRegister ? (
              <motion.div {...fieldMotion(1)}>
                <label htmlFor="email" className={LABEL_CLASS}>
                  Email
                </label>
                <input
                  id="email"
                  name="email"
                  type="email"
                  autoComplete="email"
                  required
                  maxLength={255}
                  className="folio-field mt-2"
                  placeholder="you@example.com"
                />
              </motion.div>
            ) : null}

            <motion.div {...fieldMotion(isRegister ? 2 : 1)}>
              <label htmlFor="password" className={LABEL_CLASS}>
                Password
              </label>
              <div className="relative mt-2">
                <input
                  id="password"
                  name="password"
                  type={showPassword ? "text" : "password"}
                  autoComplete={isRegister ? "new-password" : "current-password"}
                  required
                  minLength={isRegister ? 8 : undefined}
                  maxLength={100}
                  className="folio-field pr-12"
                  placeholder={isRegister ? "At least 8 characters" : "Your password"}
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((value) => !value)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                  aria-pressed={showPassword}
                  className="absolute inset-y-0 right-0 grid w-12 place-items-center text-muted transition-colors hover:text-forest"
                >
                  {showPassword ? (
                    <IconEyeOff className="h-5 w-5" />
                  ) : (
                    <IconEye className="h-5 w-5" />
                  )}
                </button>
              </div>
            </motion.div>

            {!isRegister ? (
              <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 pt-1">
                <Link
                  href="/verify-email"
                  className="inline-flex min-h-12 items-end pb-2 text-sm font-medium text-forest underline-offset-4 hover:underline"
                >
                  Resend verification email
                </Link>
                <Link
                  href="/forgot-password"
                  className="inline-flex min-h-12 items-end pb-2 text-sm font-medium text-forest underline-offset-4 hover:underline"
                >
                  Forgot password?
                </Link>
              </div>
            ) : null}

            {error ? (
              <motion.p
                role="alert"
                initial={reduce ? false : { opacity: 0, y: -4 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: MOTION_DURATION.fast, ease: MOTION_EASE }}
                className="border-l-2 border-terracotta bg-terracotta/10 px-4 py-3 text-sm leading-6 text-terracotta"
              >
                {error}
              </motion.p>
            ) : null}

            <motion.button
              type="submit"
              disabled={pending}
              {...fieldMotion(isRegister ? 3 : 2)}
              className="btn-primary group w-full"
            >
              {pending
                ? "Please wait…"
                : isRegister
                  ? "Begin your folio"
                  : "Continue your journey"}
              <IconArrowRight className="h-4 w-4 transition-transform group-hover:translate-x-1 motion-reduce:transform-none" />
            </motion.button>
          </form>

          {GOOGLE_ENABLED ? (
            <div className="mx-auto mt-6 w-full max-w-[400px]">
              <div className="flex items-center gap-3" aria-hidden="true">
                <span className="h-px flex-1 bg-line" />
                <span className="text-xs text-muted">or continue with Google</span>
                <span className="h-px flex-1 bg-line" />
              </div>
              <div className="mt-4">
                <GoogleSignInButton next={next} />
              </div>
            </div>
          ) : null}

          <p className="mt-5 border-t border-line/70 pt-4 text-center text-sm leading-6 text-muted">
            {isRegister ? "Already have an account?" : "New here?"}{" "}
            <Link
              href={`${isRegister ? "/login" : "/register"}?next=${encodeURIComponent(next)}`}
              className="inline-flex min-h-12 items-center font-medium text-forest underline-offset-4 hover:underline sm:min-h-0"
            >
              {isRegister ? "Sign in" : "Create an account"}
            </Link>
          </p>
        </div>
      </div>
    </div>
  );
}