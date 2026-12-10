"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { motion, useReducedMotion } from "motion/react";
import {
  ApiError,
  changePassword,
  getProfile,
  updateProfile,
} from "@/lib/api";
import { clearSession, ensureSession, saveSession, useSession } from "@/lib/auth";
import { MOTION_EASE } from "@/lib/motion/config";
import { publishFlash } from "@/lib/flash";
import { isValidOptionalPhone, PHONE_ERROR } from "@/lib/phone";
import { registerUserRequest } from "@/lib/user-state";
import {
  profilePayload,
  validatePasswordChange,
  validateProfile,
  type ProfileFormValues,
} from "@/lib/profile";
import type { Profile } from "@/lib/types";
import { IconCompass } from "./icons";
import { ProfileSkeleton } from "./skeleton";
import { hasProfileChanges, profileInitials } from "./account-profile-helpers";

const PROFILE_PATH = "/account/profile";
const loginHref = `/login?next=${encodeURIComponent(PROFILE_PATH)}`;

const FIELD_LABEL =
  "text-[11px] font-semibold uppercase tracking-[0.16em] text-charcoal";

const EMPTY_VALUES: ProfileFormValues = {
  name: "",
  email: "",
  phone: "",
  address: "",
  dateOfBirth: "",
};

function valuesFromProfile(profile: Profile): ProfileFormValues {
  return {
    name: profile.name ?? "",
    email: profile.email ?? "",
    phone: profile.phone ?? "",
    address: profile.address ?? "",
    dateOfBirth: profile.dateOfBirth ?? "",
  };
}

export function AccountProfile() {
  const reduce = useReducedMotion();
  const router = useRouter();
  const session = useSession();
  const accountId = session?.account.id ?? null;
  const [ready, setReady] = useState(false);
  const [accountProfile, setAccountProfile] = useState<Profile | null>(null);
  const [section, setSection] = useState<"details" | "security" | "connected">("details");

  useEffect(() => {
    let active = true;

    async function load() {
      setReady(false);
      setAccountProfile(null);
      const session = await ensureSession();
      if (!active) return;
      if (session) {
        setReady(true);
      } else {
        router.replace(loginHref);
      }
    }

    void load();
    return () => {
      active = false;
    };
  }, [accountId, router]);

  if (!ready) return <ProfileSkeleton />;

  return (
    <div className="grid min-w-0 gap-6 md:grid-cols-[15rem_minmax(0,1fr)] md:items-start lg:gap-10">
      <aside>
        {accountProfile ? (
          <div className="relative mb-8 border border-forest/20 bg-white/40 px-5 py-5 md:mb-10">
            <span aria-hidden="true" className="pointer-events-none absolute inset-1 border border-forest/10" />
            <IconCompass className="absolute right-4 top-4 h-5 w-5 text-terracotta/70" />
            <p className="eyebrow relative text-terracotta">Account holder</p>
            <div className="relative mt-3 flex items-center gap-4">
              <div aria-hidden="true" className="flex size-12 shrink-0 items-center justify-center rounded-full border border-forest/30 bg-ivory font-display text-lg text-forest">
                {profileInitials(accountProfile.name ?? "", accountProfile.username)}
              </div>
              <div className="min-w-0">
                <p className="break-words font-display text-[22px] leading-tight text-forest-deep">{accountProfile.name || accountProfile.username}</p>
                <p className="break-all text-sm text-muted">@{accountProfile.username}</p>
              </div>
            </div>
            <div className="relative mt-4 border-t border-forest/15 pt-3">
              <p className="break-all text-sm text-charcoal/80">{accountProfile.email || "No email address"}</p>
              <span className={`mt-3 inline-block -rotate-2 border px-2 py-0.5 text-[10px] font-semibold uppercase tracking-[0.16em] ${accountProfile.emailVerified === 1 ? "border-forest/40 text-forest" : "border-terracotta/50 text-terracotta"}`}>
                {accountProfile.emailVerified === 1 ? "Email verified" : "Email not verified"}
              </span>
            </div>
          </div>
        ) : <div className="mb-8 h-36 animate-pulse border border-forest/15 bg-sage/20 md:mb-10" aria-hidden="true" />}
        <nav aria-label="Account settings sections" className="flex overflow-x-auto border-b border-forest/20 md:flex-col md:overflow-visible md:border-b-0 md:border-t md:border-forest/20">
          {([
            ["details", "Personal details"],
            ["security", "Security"],
            ["connected", "Connected accounts"],
          ] as const).map(([id, label], index) => (
            <button key={id} type="button" disabled={!accountProfile && id !== "details"} aria-current={section === id ? "page" : undefined}
              onClick={() => setSection(id)}
              className={`group relative flex min-h-12 shrink-0 items-baseline gap-3 px-2 py-3 text-left transition-colors disabled:cursor-not-allowed disabled:opacity-50 md:w-full md:border-b md:border-forest/10 ${section === id ? "text-forest-deep" : "text-muted hover:text-forest"}`}>
              {section === id ? (
                <motion.span
                  layoutId="account-settings-nav-marker"
                  aria-hidden="true"
                  transition={{ duration: reduce ? 0 : 0.3, ease: MOTION_EASE }}
                  className="absolute inset-x-2 bottom-0 h-0.5 bg-terracotta md:inset-y-2.5 md:left-0 md:right-auto md:h-auto md:w-0.5"
                />
              ) : null}
              <span aria-hidden="true" className={`text-[10px] font-semibold tracking-[0.2em] transition-colors ${section === id ? "text-terracotta" : "text-muted/60"}`}>
                {String(index + 1).padStart(2, "0")}
              </span>
              <span className={`whitespace-nowrap text-sm ${section === id ? "font-semibold" : "font-medium"}`}>{label}</span>
            </button>
          ))}
        </nav>
      </aside>
      <div className="min-w-0">
        <motion.div
          hidden={section !== "details"}
          initial={false}
          animate={section === "details" ? { opacity: 1, y: 0 } : { opacity: 0, y: 6 }}
          transition={{ duration: reduce ? 0 : 0.3, ease: MOTION_EASE }}
        >
          <ProfileForm onLoaded={setAccountProfile} />
        </motion.div>
        <motion.div
          hidden={section !== "security"}
          initial={false}
          animate={section === "security" ? { opacity: 1, y: 0 } : { opacity: 0, y: 6 }}
          transition={{ duration: reduce ? 0 : 0.3, ease: MOTION_EASE }}
        >
          {accountProfile && <ChangePasswordForm profile={accountProfile} />}
        </motion.div>
        <motion.div
          hidden={section !== "connected"}
          initial={false}
          animate={section === "connected" ? { opacity: 1, y: 0 } : { opacity: 0, y: 6 }}
          transition={{ duration: reduce ? 0 : 0.3, ease: MOTION_EASE }}
        >
          {accountProfile && <ConnectedAccounts profile={accountProfile} />}
        </motion.div>
      </div>
    </div>
  );
}

function ConnectedAccounts({ profile }: { profile: Profile }) {
  return (
    <section>
      <p className="eyebrow text-terracotta">Section 03</p>
      <h2 className="mt-2 font-display text-[28px] leading-tight tracking-tight text-forest-deep">Connected accounts</h2>
      <p className="mt-2 border-b border-forest/15 pb-6 text-sm leading-6 text-muted">Review the sign-in methods and verification status for your account.</p>
      <div className="flex flex-wrap items-center justify-between gap-4 py-6">
        <div className="flex items-center gap-4">
          <svg aria-hidden="true" className="size-8 shrink-0" viewBox="0 0 48 48">
            <path fill="#4285F4" d="M43.6 24.5c0-1.4-.1-2.8-.4-4H24v7.6h11a9.4 9.4 0 0 1-4.1 6.2v5h6.6c3.9-3.6 6.1-8.8 6.1-14.8Z" />
            <path fill="#34A853" d="M24 44c5.5 0 10.1-1.8 13.5-4.8l-6.6-5c-1.8 1.2-4.1 2-6.9 2-5.3 0-9.8-3.6-11.4-8.5H5.8v5.2A20.4 20.4 0 0 0 24 44Z" />
            <path fill="#FBBC05" d="M12.6 27.7a12.2 12.2 0 0 1 0-7.4v-5.2H5.8a20 20 0 0 0 0 17.8l6.8-5.2Z" />
            <path fill="#EA4335" d="M24 11.8c3 0 5.6 1 7.7 3l5.8-5.8A19.4 19.4 0 0 0 24 4 20.4 20.4 0 0 0 5.8 15.1l6.8 5.2c1.6-4.9 6.1-8.5 11.4-8.5Z" />
          </svg>
          <div><h3 className="font-semibold">Google</h3><p className="text-sm text-muted">{profile.googleLinked ? "Google sign-in is connected." : "Google sign-in is not connected."}</p></div>
        </div>
        <span className="border border-forest/25 bg-sage/15 px-2.5 py-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-forest">{profile.googleLinked ? "Connected" : "Not connected"}</span>
      </div>
      <div className="border-t border-line pt-6">
        <h3 className="font-semibold">Email verification</h3>
        <p className="mt-1 break-all text-sm text-muted">{profile.email || "No email address"}</p>
        <p className="mt-2 text-sm font-medium text-forest">{profile.emailVerified === 1 ? "Verified" : "Not verified"}</p>
      </div>
    </section>
  );
}

function ProfileForm({ onLoaded }: { onLoaded: (profile: Profile) => void }) {
  const router = useRouter();
  const session = useSession();
  const accountId = session?.account.id ?? null;
  const [profile, setProfile] = useState<Profile | null>(null);
  const [values, setValues] = useState<ProfileFormValues>(EMPTY_VALUES);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [touched, setTouched] = useState<Partial<Record<keyof ProfileFormValues, boolean>>>({});

  useEffect(() => {
    const controller = new AbortController();
    const untrack = registerUserRequest(controller);
    let active = true;

    async function load() {
      setLoading(true);
      setError(null);
      const session = await ensureSession();
      if (!active || controller.signal.aborted) return;
      if (!session) {
        router.replace(loginHref);
        return;
      }

      try {
        const result = await getProfile(session.accessToken, controller.signal);
        if (!active || controller.signal.aborted) return;
        setProfile(result);
        onLoaded(result);
        setValues(valuesFromProfile(result));
        setError(null);
        setLoading(false);
      } catch (err) {
        if (!active || controller.signal.aborted) return;
        if (err instanceof ApiError && err.status === 401) {
          clearSession();
          router.replace(loginHref);
          return;
        }
        setError(err instanceof ApiError ? err.message : "Could not load your profile.");
        setLoading(false);
      }
    }

    void load();
    return () => {
      active = false;
      untrack();
      controller.abort();
    };
  }, [accountId, onLoaded, reloadKey, router]);

  function update<K extends keyof ProfileFormValues>(field: K, value: ProfileFormValues[K]) {
    setValues((current) => ({ ...current, [field]: value }));
    setNotice(null);
    setError(null);
  }

  async function onSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;

    const validation = validateProfile(values);
    if (validation) {
      setError(validation);
      setTouched({ name: true, email: true, phone: true, address: true, dateOfBirth: true });
      setNotice(null);
      return;
    }

    setPending(true);
    setError(null);
    setNotice(null);

    try {
      const session = await ensureSession();
      if (!session) {
        router.replace(loginHref);
        return;
      }

      const previousEmail = profile?.email ?? null;
      const updated = await updateProfile(session.accessToken, profilePayload(values));
      const emailChanged =
        updated.email !== null &&
        updated.email.toLowerCase() !== (previousEmail ?? "").toLowerCase();

      setProfile(updated);
      onLoaded(updated);
      setValues(valuesFromProfile(updated));
      setNotice(emailChanged ? "Profile saved. We sent a verification link to the new email address." : null);
      publishFlash("Your profile has been saved.");
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearSession();
        router.replace(loginHref);
        return;
      }
      setError(err instanceof ApiError ? err.message : "Could not save your profile. Try again.");
    } finally {
      setPending(false);
    }
  }

  if (loading) {
    return (
      <div role="status" aria-live="polite" className="py-2">
        <span className="sr-only">Loading your profile…</span>
        <div aria-hidden="true" className="space-y-6"><div className="h-7 w-48 animate-pulse bg-sage/20" /><div className="h-4 w-2/3 animate-pulse bg-sage/20" /><div className="grid gap-5 sm:grid-cols-2">{Array.from({length: 5}, (_, i) => <div key={i} className="h-16 animate-pulse border-b border-forest/10 bg-sage/20" />)}</div></div>
      </div>
    );
  }

  if (!profile) {
    return (
      <div role="alert" className="border-l-2 border-terracotta bg-terracotta/10 px-4 py-4">
        <p className="font-medium text-terracotta">We could not load your profile.</p>
        <p className="mt-1 text-sm leading-6 text-muted">{error}</p>
        <button
          type="button"
          onClick={() => setReloadKey((key) => key + 1)}
          className="btn-secondary btn-rect mt-4"
        >
          Try again
        </button>
      </div>
    );
  }

  const verified = profile.emailVerified === 1;
  const validation = validateProfile(values);
  const validationField = validation?.startsWith("Name") ? "name" : validation?.startsWith("Email") ? "email" : validation?.startsWith("Phone") ? "phone" : validation?.startsWith("Address") ? "address" : validation?.startsWith("Date") ? "dateOfBirth" : null;
  const inlineError = (field: keyof ProfileFormValues) => {
    if (field === "phone" && touched.phone && !isValidOptionalPhone(values.phone)) return `Phone: ${PHONE_ERROR}`;
    return validationField === field && touched[field] ? validation : null;
  };

  return (
    <section>
      <div className="flex flex-wrap items-start justify-between gap-3 border-b border-forest/15 pb-5">
        <div>
          <p className="eyebrow text-terracotta">Section 01</p>
          <h2 className="mt-2 font-display text-[28px] leading-tight tracking-tight text-forest-deep">Personal details</h2>
          <p className="mt-2 text-sm text-muted">Keep your contact information up to date for your journeys.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {profile.googleLinked ? (
            <span className="border border-forest/20 bg-white/50 px-2.5 py-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-charcoal">
              Google linked
            </span>
          ) : null}
          <span
            className={`inline-flex items-center gap-1.5 border px-2.5 py-1 text-[11px] font-semibold uppercase tracking-[0.14em] ${
              verified
                ? "border-forest/25 bg-sage/15 text-forest"
                : "border-terracotta/40 bg-terracotta/10 text-terracotta"
            }`}
          >
            <span aria-hidden="true" className={`size-1.5 rounded-full ${verified ? "bg-forest" : "bg-terracotta"}`} />
            {verified ? "Email verified" : "Email not verified"}
          </span>
        </div>
      </div>

      {!verified ? (
        <p className="mt-5 border-l-2 border-terracotta bg-white/40 px-4 py-3 text-sm leading-6 text-muted">
          Your email is not verified yet. Use the link in the verification email, or change the
          address below and we will send a fresh link. Changing it resets verification until the
          new address is confirmed.
        </p>
      ) : null}

      <form onSubmit={onSubmit} noValidate className="mt-8 space-y-6">
        <div className="grid min-w-0 gap-5 sm:grid-cols-2">
          <div>
            <label htmlFor="profile-name" className={FIELD_LABEL}>
              Full name <span className="font-normal text-muted">(required)</span>
            </label>
            <input
              id="profile-name"
              autoComplete="name"
              required
              maxLength={255}
              value={values.name}
              onChange={(event) => update("name", event.target.value)}
              onBlur={() => setTouched((current) => ({ ...current, name: true }))}
              aria-invalid={!!inlineError("name")}
              aria-describedby={inlineError("name") ? "profile-name-error" : undefined}
              className="folio-field mt-2"
              placeholder="Your name"
            />
            {inlineError("name") && <p id="profile-name-error" className="mt-1 text-sm text-red-700">{inlineError("name")}</p>}
          </div>

          <div>
            <label htmlFor="profile-email" className={FIELD_LABEL}>
              Email
            </label>
            <input
              id="profile-email"
              type="email"
              autoComplete="email"
              maxLength={255}
              value={values.email}
              onChange={(event) => update("email", event.target.value)}
              onBlur={() => setTouched((current) => ({ ...current, email: true }))}
              aria-invalid={!!inlineError("email")}
              aria-describedby={inlineError("email") ? "profile-email-error profile-email-help" : "profile-email-help"}
              className="folio-field mt-2"
              placeholder="you@example.com"
            />
            {inlineError("email") && <p id="profile-email-error" className="mt-1 text-sm text-red-700">{inlineError("email")}</p>}
            <p id="profile-email-help" className="mt-1.5 text-xs leading-5 text-muted">
              Changing this address signs you out and requires re-verification.
            </p>
          </div>

          <div>
            <label htmlFor="profile-phone" className={FIELD_LABEL}>
              Phone <span className="font-normal text-muted">(optional)</span>
            </label>
            <input
              id="profile-phone"
              type="tel"
              inputMode="tel"
              autoComplete="tel"
              maxLength={20}
              value={values.phone}
              onChange={(event) => update("phone", event.target.value)}
              onBlur={() => setTouched((current) => ({ ...current, phone: true }))}
              aria-invalid={!!inlineError("phone")}
              aria-describedby={inlineError("phone") ? "profile-phone-error" : undefined}
              className="folio-field mt-2"
              placeholder="+84 ..."
            />
            {inlineError("phone") && <p id="profile-phone-error" className="mt-1 text-sm text-red-700">{inlineError("phone")}</p>}
          </div>

          <div>
            <label htmlFor="profile-birth" className={FIELD_LABEL}>
              Date of birth <span className="font-normal text-muted">(optional)</span>
            </label>
            <input
              id="profile-birth"
              type="date"
              value={values.dateOfBirth}
              onChange={(event) => update("dateOfBirth", event.target.value)}
              onBlur={() => setTouched((current) => ({ ...current, dateOfBirth: true }))}
              aria-invalid={!!inlineError("dateOfBirth")}
              aria-describedby={inlineError("dateOfBirth") ? "profile-birth-error" : undefined}
              className="folio-field mt-2"
            />
            {inlineError("dateOfBirth") && <p id="profile-birth-error" className="mt-1 text-sm text-red-700">{inlineError("dateOfBirth")}</p>}
          </div>

          <div className="sm:col-span-2">
            <label htmlFor="profile-address" className={FIELD_LABEL}>
              Address <span className="font-normal text-muted">(optional)</span>
            </label>
            <input
              id="profile-address"
              autoComplete="street-address"
              maxLength={255}
              value={values.address}
              onChange={(event) => update("address", event.target.value)}
              className="folio-field mt-2"
              placeholder="Street, city, country"
            />
          </div>
        </div>

        {error ? (
          <p
            role="alert"
            className="border-l-2 border-terracotta bg-terracotta/10 px-4 py-3 text-sm text-terracotta"
          >
            {error}
          </p>
        ) : null}

        {notice ? (
          <p
            role="status"
            className="border-l-2 border-forest/50 bg-sage/15 px-4 py-3 text-sm text-forest"
          >
            {notice}
          </p>
        ) : null}

        <div className="flex flex-wrap items-center justify-between gap-3 border-t border-line pt-5">
          <p className="text-xs leading-5 text-muted">
            Your name is required. Other details help us prepare your journey.
          </p>
          <button type="submit" disabled={pending || !hasProfileChanges(valuesFromProfile(profile), values)} className="btn-primary btn-rect">
            {pending ? "Saving…" : "Save changes"}
          </button>
        </div>
      </form>
    </section>
  );
}

function ChangePasswordForm({ profile }: { profile: Profile | null }) {
  const router = useRouter();
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmation, setConfirmation] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const [visible, setVisible] = useState({ current: false, next: false, confirmation: false });
  const [passwordTouched, setPasswordTouched] = useState({ next: false, confirmation: false });
  const nextError = passwordTouched.next && newPassword
    ? newPassword.length < 8 || newPassword.length > 100
      ? "Password must be between 8 and 100 characters."
      : new TextEncoder().encode(newPassword).length > 72
        ? "Password must be at most 72 bytes."
        : newPassword === currentPassword ? "New password must be different from the current password." : null
    : null;
  const confirmationError = passwordTouched.confirmation && confirmation && confirmation !== newPassword
    ? "New passwords do not match." : null;

  async function onSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;

    const validation = validatePasswordChange(currentPassword, newPassword, confirmation);
    if (validation) {
      setError(validation);
      setNotice(null);
      return;
    }

    setPending(true);
    setError(null);
    setNotice(null);

    try {
      const session = await ensureSession();
      if (!session) {
        router.replace(loginHref);
        return;
      }

      const updated = await changePassword(session.accessToken, {
        currentPassword,
        newPassword,
      });
      // Keep the current session usable with the fresh access token from the response.
      saveSession(updated);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmation("");
      publishFlash("Your password has been changed.", { description: "Your current session stays signed in." });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearSession();
        router.replace(loginHref);
        return;
      }
      // A wrong current password is a 400; keep the user signed in and show it inline.
      setError(err instanceof ApiError ? err.message : "Could not change your password. Try again.");
    } finally {
      setPending(false);
    }
  }

  if (profile && !profile.passwordSet) {
    return (
      <section>
        <p className="eyebrow text-terracotta">Section 02</p>
        <h2 className="mt-2 font-display text-[28px] leading-tight tracking-tight text-forest-deep">Password</h2>
        <p className="mt-2 text-sm leading-6 text-muted">
          This account signs in with Google, so it does not have a password yet. To add one, use
          the password reset link and we will email you a secure way to set it.
        </p>
        <Link href="/forgot-password" className="btn-secondary btn-rect mt-5 inline-flex">
          Set a password
        </Link>
        <p className="mt-3 text-xs leading-5 text-muted">
          You can keep signing in with Google in the meantime.
        </p>
      </section>
    );
  }

  return (
    <section>
      <p className="eyebrow text-terracotta">Section 02</p>
      <h2 className="mt-2 font-display text-[28px] leading-tight tracking-tight text-forest-deep">Change password</h2>
      <p className="mt-2 border-b border-forest/15 pb-5 text-sm leading-6 text-muted">
        Changing your password signs out other sessions immediately. Your current session stays signed in.
      </p>

      <form onSubmit={onSubmit} className="mt-8 space-y-6">
        <div>
          <label htmlFor="current-password" className={FIELD_LABEL}>
            Current password
          </label>
          <div className="relative">
          <input
            id="current-password"
            type={visible.current ? "text" : "password"}
            autoComplete="current-password"
            required
            maxLength={100}
            value={currentPassword}
            onChange={(event) => setCurrentPassword(event.target.value)}
            className="folio-field mt-2 pr-20"
            placeholder="Your current password"
          />
          <button type="button" aria-label={visible.current ? "Hide current password" : "Show current password"} aria-pressed={visible.current} onClick={() => setVisible((v) => ({ ...v, current: !v.current }))} className="absolute right-1 top-2 grid min-h-11 items-center px-3 text-[11px] font-semibold uppercase tracking-[0.14em] text-forest transition-colors hover:text-forest-deep">{visible.current ? "Hide" : "Show"}</button>
          </div>
        </div>

        <div>
          <label htmlFor="new-password" className={FIELD_LABEL}>
            New password
          </label>
          <div className="relative">
          <input
            id="new-password"
            type={visible.next ? "text" : "password"}
            autoComplete="new-password"
            required
            minLength={8}
            maxLength={100}
            value={newPassword}
            onChange={(event) => setNewPassword(event.target.value)}
            onBlur={() => setPasswordTouched((v) => ({ ...v, next: true }))}
            aria-invalid={!!nextError}
            aria-describedby={nextError ? "new-password-help new-password-error" : "new-password-help"}
            className="folio-field mt-2 pr-20"
            placeholder="At least 8 characters"
          />
          <button type="button" aria-label={visible.next ? "Hide new password" : "Show new password"} aria-pressed={visible.next} onClick={() => setVisible((v) => ({ ...v, next: !v.next }))} className="absolute right-1 top-2 grid min-h-11 items-center px-3 text-[11px] font-semibold uppercase tracking-[0.14em] text-forest transition-colors hover:text-forest-deep">{visible.next ? "Hide" : "Show"}</button>
          </div>
          <p id="new-password-help" className="mt-1.5 text-xs leading-5 text-muted">Use 8–100 characters, with a maximum of 72 bytes. Choose a different password from your current one.</p>
          {nextError && <p id="new-password-error" className="mt-1 text-sm text-red-700">{nextError}</p>}
        </div>

        <div>
          <label htmlFor="confirm-password" className={FIELD_LABEL}>
            Confirm new password
          </label>
          <div className="relative">
          <input
            id="confirm-password"
            type={visible.confirmation ? "text" : "password"}
            autoComplete="new-password"
            required
            minLength={8}
            maxLength={100}
            value={confirmation}
            onChange={(event) => setConfirmation(event.target.value)}
            onBlur={() => setPasswordTouched((v) => ({ ...v, confirmation: true }))}
            aria-invalid={!!confirmationError}
            aria-describedby={confirmationError ? "confirm-password-error" : undefined}
            className="folio-field mt-2 pr-20"
            placeholder="Repeat the new password"
          />
          <button type="button" aria-label={visible.confirmation ? "Hide password confirmation" : "Show password confirmation"} aria-pressed={visible.confirmation} onClick={() => setVisible((v) => ({ ...v, confirmation: !v.confirmation }))} className="absolute right-1 top-2 grid min-h-11 items-center px-3 text-[11px] font-semibold uppercase tracking-[0.14em] text-forest transition-colors hover:text-forest-deep">{visible.confirmation ? "Hide" : "Show"}</button>
          </div>
          {confirmationError && <p id="confirm-password-error" className="mt-1 text-sm text-red-700">{confirmationError}</p>}
        </div>

        {error ? (
          <p
            role="alert"
            className="border-l-2 border-terracotta bg-terracotta/10 px-4 py-3 text-sm text-terracotta"
          >
            {error}
          </p>
        ) : null}

        {notice ? (
          <p
            role="status"
            className="border-l-2 border-forest/50 bg-sage/15 px-4 py-3 text-sm text-forest"
          >
            {notice}
          </p>
        ) : null}

        <button type="submit" disabled={pending} className="btn-primary btn-rect w-full">
          {pending ? "Changing…" : "Change password"}
        </button>
      </form>
    </section>
  );
}
