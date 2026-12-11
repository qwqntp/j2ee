import type {
  Account,
  AccountCreateInput,
  AuditLog,
  AccountRoleResponse,
  AccountUpdateInput,
  AccommodationInput,
  AccommodationRow,
  AdminAccount,
  AdminBookingListItem,
  AdminInvoiceListItem,
  AdminStats,
  AdminTour,
  AdminTourRating,
  AuthSession,
  Booking,
  DepartureInput,
  DestinationInput,
  DestinationRow,
  GuideInput,
  GuideRow,
  ImageInput,
  ImageRow,
  Invoice,
  PageData,
  Payment,
  Profile,
  Promotion,
  PromotionInput,
  TourDestinationOption,
  TourDetail,
  TourDeparture,
  TourInput,
  TourRating,
  TourRatingPage,
  TourSummary,
  VehicleInput,
  VehicleRow,
  VnpayReconcile,
  VnpayStart,
  VnpayStatus,
} from "./types";
import { getCsrfToken } from "./csrf-token";
import { saveSession } from "./session";
import { buildBookingListQuery, type BookingListFilters } from "./booking-list";
import { buildInvoiceListQuery, type InvoiceListFilters } from "./admin-invoices";
import { buildTourApiQuery, type TourFilters } from "./tour-filters";
import { buildAdminTourListQuery, type AdminTourFilters } from "./admin-tours";

type Envelope<T> = {
  success: boolean;
  message: string;
  data: T | null;
  timestamp: string;
};

export type ApiFieldErrors = Record<string, string>;

function formatFieldErrorDetails(message: string, fieldErrors: ApiFieldErrors): string {
  const details = Object.entries(fieldErrors)
    .map(([field, problem]) => `${field}: ${problem}`)
    .join("; ");
  if (!details || message.includes(details)) return message;
  return message ? `${message}: ${details}` : details;
}

/** Validation failures carry a field -> message map in the envelope data. */
export function parseApiFieldErrors(data: unknown): ApiFieldErrors | null {
  if (data === null || typeof data !== "object" || Array.isArray(data)) return null;
  const entries = Object.entries(data as Record<string, unknown>);
  if (entries.length === 0 || entries.some(([, value]) => typeof value !== "string")) return null;
  return Object.fromEntries(entries) as ApiFieldErrors;
}

export function formatApiError(error: unknown, fallback: string): string {
  if (!(error instanceof ApiError)) return fallback;
  if (error.fieldErrors) return formatFieldErrorDetails(error.message, error.fieldErrors);
  return error.message || fallback;
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly retryAfterSeconds: number | null = null,
    readonly fieldErrors: ApiFieldErrors | null = null,
  ) {
    super(fieldErrors ? formatFieldErrorDetails(message, fieldErrors) : message);
    this.name = "ApiError";
  }
}

const BASE_URL = (
  process.env.API_URL ||
  process.env.NEXT_PUBLIC_API_URL ||
  // Production builds default to the deployed backend until the hosting
  // environment sets NEXT_PUBLIC_API_URL; dev/test keep the local backend.
  (process.env.NODE_ENV === "production"
    ? "https://be-tour-cb9a2402bda7.herokuapp.com"
    : "http://localhost:8080")
).replace(/\/$/, "");

type RequestOptions = {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  body?: unknown;
  form?: FormData;
  /** @deprecated Ignored: cookie auth sends no Authorization header. */
  token?: string;
  allowEmpty?: boolean;
  signal?: AbortSignal;
  cache?: RequestCache;
  rawText?: boolean;
};

// Server renders fill a `use cache` entry and can wait on a cold database pool.
const TIMEOUT_MS = 30_000;

let refreshInFlight: Promise<boolean> | null = null;

function shouldRefreshSession(path: string): boolean {
  return !path.startsWith("/api/auth/login")
    && !path.startsWith("/api/auth/register")
    && !path.startsWith("/api/auth/refresh")
    && !path.startsWith("/api/auth/google")
    && !path.startsWith("/api/auth/logout")
    && !path.startsWith("/api/auth/email-change/verify");
}

async function refreshSessionOnce(): Promise<boolean> {
  if (refreshInFlight) return refreshInFlight;
  refreshInFlight = (async () => {
    try {
      const csrfToken = getCsrfToken();
      const response = await fetch(`${BASE_URL}/api/auth/refresh`, {
        method: "POST",
        headers: {
          Accept: "application/json",
          ...(csrfToken !== null ? { "X-XSRF-TOKEN": csrfToken } : {}),
        },
        credentials: "include",
      });
      if (!response.ok) return false;
      const envelope = (await response.json().catch(() => null)) as Envelope<AuthSession> | null;
      if (!envelope?.success || !envelope.data?.account) return false;
      saveSession({ accessToken: "", account: envelope.data.account, csrfToken: envelope.data.csrfToken });
      return true;
    } catch {
      return false;
    } finally {
      refreshInFlight = null;
    }
  })();
  return refreshInFlight;
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  return requestOnce<T>(path, options, false);
}

async function requestOnce<T>(path: string, options: RequestOptions, isRetry: boolean): Promise<T> {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), TIMEOUT_MS);
  const method = options.method ?? "GET";
  const csrfToken = ["POST", "PUT", "PATCH", "DELETE"].includes(method) ? getCsrfToken() : null;

  try {
    const response = await fetch(`${BASE_URL}${path}`, {
      method,
      headers: {
        Accept: options.rawText ? "application/json, text/csv" : "application/json",
        ...(options.form || options.body === undefined ? {} : { "Content-Type": "application/json" }),
        ...(csrfToken !== null ? { "X-XSRF-TOKEN": csrfToken } : {}),
      },
      body: options.form ?? (options.body === undefined ? undefined : JSON.stringify(options.body)),
      credentials: "include",
      signal: options.signal ? AbortSignal.any([options.signal, controller.signal]) : controller.signal,
      ...(options.cache ? { cache: options.cache } : {}),
    });

    const envelope = !response.ok || !options.rawText
      ? (await response.json().catch(() => null)) as Envelope<T> | null
      : null;

    if (!response.ok) {
      if (response.status === 401 && !isRetry && shouldRefreshSession(path) && (await refreshSessionOnce())) {
        return requestOnce<T>(path, options, true);
      }
      const retryAfter = response.headers.get("Retry-After");
      throw new ApiError(
        response.status,
        envelope?.message || `Request failed (${response.status})`,
        retryAfter !== null && /^\d+$/.test(retryAfter) ? Number(retryAfter) : null,
        parseApiFieldErrors(envelope?.data),
      );
    }

    if (options.rawText) {
      return (await response.text()) as T;
    }

    if (!envelope || !envelope.success) {
      throw new ApiError(
        response.status,
        envelope?.message || "Unexpected API response",
        null,
        parseApiFieldErrors(envelope?.data),
      );
    }

    if (envelope.data === null && !options.allowEmpty) {
      throw new ApiError(response.status, envelope.message || "Unexpected API response");
    }

    return envelope.data as T;
  } catch (error) {
    if (controller.signal.aborted) {
      throw new ApiError(504, "The booking service took too long to respond.");
    }
    throw error;
  } finally {
    clearTimeout(timeout);
  }
}

/** Invalidates same-origin cached tour reads after a successful admin mutation. */
export async function revalidateAdminCache(tourId?: number): Promise<void> {
  // The same-origin route cannot read the cross-site auth cookies, so mint a
  // short-lived admin token from the backend and present it as a Bearer token.
  let authorization: string | undefined;
  try {
    const minted = await apiRequest<{ token: string }>("/api/auth/revalidate-token", { method: "POST", body: {} });
    if (minted?.token) authorization = `Bearer ${minted.token}`;
  } catch {
    // Fall back to cookie forwarding in the route handler.
  }
  const response = await fetch("/api/admin/revalidate", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      ...(authorization ? { Authorization: authorization } : {}),
    },
    credentials: "include",
    body: JSON.stringify(tourId === undefined ? {} : { tourId }),
  });
  if (!response.ok) {
    throw new ApiError(response.status, "Could not refresh the public catalogue cache.");
  }
}

export function uploadImage(
  token: string,
  file: File,
): Promise<{ url: string; publicId: string }> {
  const form = new FormData();
  form.append("file", file);
  return apiRequest<{ url: string; publicId: string }>("/api/admin/uploads", {
    method: "POST",
    token,
    form,
  });
}

export function getAdminPassengers(token: string, id: number): Promise<import("./admin-passengers").PassengerManifest> {
  return apiRequest(`/api/admin/departures/${id}/passengers`, { token });
}

export function listAdminPayments(token: string, query: string): Promise<PageData<import("./admin-payments").AdminPayment>> {
  return apiRequest(`/api/admin/payments?${query}`, { token });
}

export function reconcileAdminPayment(token: string, id: number): Promise<import("./types").VnpayReconcile> {
  return apiRequest(`/api/admin/payments/${id}/reconcile`, { method: "POST", token });
}

export function listAdminCustomers(token: string, page: number, q: string): Promise<PageData<import("./admin-customers").AdminCustomer>> {
  return apiRequest(`/api/admin/customers?${new URLSearchParams({ page: String(page), size: "10", q })}`, { token });
}

export function getAdminCustomer(token: string, id: number): Promise<import("./admin-customers").AdminCustomer> {
  return apiRequest(`/api/customers/${id}`, { token });
}

export function listAdminCustomerBookings(token: string, id: number, page: number): Promise<PageData<import("./admin-customers").AdminCustomerBooking>> {
  return apiRequest(`/api/admin/customers/${id}/bookings?page=${page}&size=10`, { token });
}

export function getTours(
  filters: TourFilters,
  page: number,
  size = 9,
): Promise<PageData<TourSummary>> {
  const query = buildTourApiQuery(filters, page, size);
  return apiRequest<PageData<TourSummary>>(`/api/tours?${query}`);
}

export function getTourDestinations(): Promise<TourDestinationOption[]> {
  return apiRequest<TourDestinationOption[]>("/api/tours/destinations");
}

export function getFeaturedTours(): Promise<PageData<TourSummary>> {
  return apiRequest<PageData<TourSummary>>("/api/tours?page=0&size=6");
}

export function getTour(id: number): Promise<TourDetail> {
  return apiRequest<TourDetail>(`/api/tours/${id}`);
}

export function getTourRatings(tourId: number, page = 0, size = 5): Promise<TourRatingPage> {
  return apiRequest<TourRatingPage>(`/api/tours/${tourId}/ratings?page=${page}&size=${size}`);
}

export function createTourRating(
  token: string,
  tourId: number,
  input: { bookingId: number; rating: number; comment?: string | null },
): Promise<TourRating> {
  return apiRequest<TourRating>(`/api/tours/${tourId}/ratings`, {
    method: "POST",
    token,
    body: input,
  });
}

export type AdminRatingFilters = { status?: string; tourId?: number };

export function buildAdminRatingsQuery(
  page: number,
  size: number,
  filters: AdminRatingFilters = {},
): string {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (filters.status) params.set("status", filters.status);
  if (filters.tourId !== undefined) params.set("tourId", String(filters.tourId));
  return `?${params.toString()}`;
}

export function listAdminRatings(
  token: string,
  page = 0,
  size = 20,
  filters: AdminRatingFilters = {},
): Promise<PageData<AdminTourRating>> {
  return apiRequest<PageData<AdminTourRating>>(
    `/api/admin/ratings${buildAdminRatingsQuery(page, size, filters)}`,
    { token },
  );
}

export function deleteRating(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/admin/ratings/${id}`, {
    method: "DELETE",
    token,
    allowEmpty: true,
  });
}

export function register(input: {
  username: string;
  password: string;
  email: string;
}): Promise<AuthSession> {
  return apiRequest<AuthSession>("/api/auth/register", { method: "POST", body: input });
}

export function login(input: {
  username: string;
  password: string;
}): Promise<AuthSession> {
  return apiRequest<AuthSession>("/api/auth/login", { method: "POST", body: input });
}

export function googleSignIn(idToken: string): Promise<AuthSession> {
  return apiRequest<AuthSession>("/api/auth/google", {
    method: "POST",
    body: { idToken },
  });
}

export function refresh(): Promise<AuthSession> {
  return apiRequest<AuthSession>("/api/auth/refresh", { method: "POST" });
}

export function logout(): Promise<void> {
  return apiRequest<void>("/api/auth/logout", {
    method: "POST",
    allowEmpty: true,
  });
}

export function getMe(): Promise<Account> {
  return apiRequest<Account>("/api/auth/me", { cache: "no-store" });
}

export function listAdminAccounts(
  token: string,
  page = 0,
  size = 100,
): Promise<PageData<AdminAccount>> {
  return apiRequest<PageData<AdminAccount>>(`/api/accounts?page=${page}&size=${size}`, { token });
}

export function listAccountRoles(token: string): Promise<AccountRoleResponse[]> {
  return apiRequest<PageData<AccountRoleResponse>>(
    "/api/account-roles?page=0&size=100",
    { token },
  ).then((page) => page.content);
}

export function updateAdminAccount(
  token: string,
  id: number,
  input: AccountUpdateInput,
): Promise<AdminAccount> {
  return apiRequest<AdminAccount>(`/api/accounts/${id}`, { method: "PUT", token, body: input });
}

export function createAdminAccount(token: string, input: AccountCreateInput): Promise<AdminAccount> {
  return apiRequest<AdminAccount>("/api/accounts", { method: "POST", token, body: input });
}

export function deleteAdminAccount(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/accounts/${id}`, { method: "DELETE", token, allowEmpty: true });
}

export type TravelerInput = {
  fullName: string;
  phone?: string;
  email?: string;
  dateOfBirth?: string;
  gender?: string;
  idDocument?: string;
};

export function createBooking(
  token: string,
  input: {
    departureId: number;
    guestCount: number;
    note?: string;
    travelers?: TravelerInput[];
    promotionCode?: string;
    accountId?: number;
  },
): Promise<Booking> {
  return apiRequest<Booking>("/api/bookings", {
    method: "POST",
    token,
    body: input,
  });
}

export function getBooking(token: string, id: number, signal?: AbortSignal): Promise<Booking> {
  return apiRequest<Booking>(`/api/bookings/${id}`, { token, signal, cache: "no-store" });
}

export function listBookings(
  token: string,
  page = 0,
  size = 10,
  filters: BookingListFilters = {},
  signal?: AbortSignal,
): Promise<PageData<Booking>> {
  const query = buildBookingListQuery({ page, size, ...filters });
  return apiRequest<PageData<Booking>>(`/api/bookings?${query}`, {
    token,
    signal,
    cache: "no-store",
  });
}

export function listAdminBookings(
  token: string,
  page = 0,
  size = 10,
  filters: BookingListFilters = {},
  signal?: AbortSignal,
): Promise<PageData<AdminBookingListItem>> {
  const query = buildBookingListQuery({ page, size, ...filters });
  return apiRequest<PageData<AdminBookingListItem>>(`/api/admin/bookings?${query}`, {
    token,
    signal,
    cache: "no-store",
  });
}

export function listBookingPayments(token: string, bookingId: number): Promise<Payment[]> {
  return apiRequest<Payment[]>(`/api/bookings/${bookingId}/payments`, { token });
}

export function cancelBooking(token: string, id: number): Promise<Booking> {
  return apiRequest<Booking>(`/api/bookings/${id}/cancel`, { method: "POST", token });
}

export function payBooking(token: string, id: number): Promise<Payment> {
  return apiRequest<Payment>(`/api/bookings/${id}/payments/mock`, { method: "POST", token });
}

export function startVnpay(token: string, bookingId: number): Promise<VnpayStart> {
  return apiRequest<VnpayStart>(`/api/bookings/${bookingId}/payments/vnpay`, { method: "POST", token });
}

export function verifyVnpayReturn(token: string, query: string): Promise<VnpayStatus> {
  return apiRequest<VnpayStatus>("/api/payments/vnpay/return", { method: "POST", token, body: { query } });
}

export function getVnpayStatus(token: string, reference: string): Promise<VnpayStatus> {
  return apiRequest<VnpayStatus>(`/api/payments/vnpay/status/${encodeURIComponent(reference)}`, { token });
}

export function reconcileVnpayBooking(token: string, bookingId: number): Promise<VnpayReconcile> {
  return apiRequest<VnpayReconcile>(`/api/bookings/${bookingId}/payments/vnpay/reconcile`, {
    method: "POST",
    token,
  });
}

export function confirmBooking(token: string, id: number): Promise<Booking> {
  return apiRequest<Booking>(`/api/bookings/${id}/confirm`, { method: "POST", token });
}

export function completeBooking(token: string, id: number): Promise<Booking> {
  return apiRequest<Booking>(`/api/bookings/${id}/complete`, { method: "POST", token });
}

export function listMyInvoices(
  token: string,
  page = 0,
  size = 100,
  signal?: AbortSignal,
): Promise<PageData<Invoice>> {
  return apiRequest<PageData<Invoice>>(`/api/invoices/me?page=${page}&size=${size}`, {
    token,
    signal,
    cache: "no-store",
  });
}

export function listInvoices(
  token: string,
  page = 0,
  size = 10,
  filters: InvoiceListFilters = {},
  signal?: AbortSignal,
): Promise<PageData<AdminInvoiceListItem>> {
  const query = buildInvoiceListQuery({ page, size, ...filters });
  return apiRequest<PageData<AdminInvoiceListItem>>(`/api/invoices?${query}`, {
    token,
    signal,
    cache: "no-store",
  });
}

export function getMyInvoiceByBooking(
  token: string,
  bookingId: number,
  signal?: AbortSignal,
): Promise<Invoice> {
  return apiRequest<Invoice>(`/api/invoices/me/by-booking/${bookingId}`, {
    token,
    signal,
    cache: "no-store",
  });
}

export function getInvoiceByBooking(
  token: string,
  bookingId: number,
  signal?: AbortSignal,
): Promise<Invoice> {
  return apiRequest<Invoice>(`/api/invoices/by-booking/${bookingId}`, {
    token,
    signal,
    cache: "no-store",
  });
}

export type ProfileInput = {
  name: string;
  phone?: string;
  address?: string;
  dateOfBirth?: string;
};

export function getProfile(token: string, signal?: AbortSignal): Promise<Profile> {
  return apiRequest<Profile>("/api/profile", { token, signal, cache: "no-store" });
}

export function updateProfile(token: string, input: ProfileInput): Promise<Profile> {
  return apiRequest<Profile>("/api/profile", { method: "PUT", token, body: input });
}

export function changePassword(
  token: string,
  input: { currentPassword: string; newPassword: string },
): Promise<AuthSession> {
  return apiRequest<AuthSession>("/api/auth/change-password", {
    method: "POST",
    token,
    body: input,
  });
}

export function verifyEmail(token: string): Promise<void> {
  return apiRequest<void>("/api/auth/verify-email", {
    method: "POST",
    body: { token },
    allowEmpty: true,
  });
}

export type EmailChangeInput =
  | { newEmail: string; currentPassword: string; emailProof?: never }
  | { newEmail: string; emailProof: string; currentPassword?: never };

export function requestEmailChangeProof(): Promise<void> {
  return apiRequest<void>("/api/auth/email-change/reauth", { method: "POST", allowEmpty: true });
}

export type PendingEmailState = { pendingEmail: string | null };

export function requestEmailChange(input: EmailChangeInput): Promise<PendingEmailState> {
  return apiRequest<PendingEmailState>("/api/auth/email-change", { method: "POST", body: input });
}

export function resendEmailChange(): Promise<PendingEmailState> {
  return apiRequest<PendingEmailState>("/api/auth/email-change/resend", { method: "POST" });
}

export function cancelEmailChange(): Promise<PendingEmailState> {
  return apiRequest<PendingEmailState>("/api/auth/email-change/cancel", { method: "POST" });
}

export function verifyEmailChange(token: string): Promise<void> {
  return apiRequest<void>("/api/auth/email-change/verify", { method: "POST", body: { token }, allowEmpty: true });
}

export async function resendVerification(email: string): Promise<void> {
  await apiRequest<void>("/api/auth/resend-verification", {
    method: "POST",
    body: { email },
    allowEmpty: true,
  });
}

export async function forgotPassword(email: string): Promise<void> {
  await apiRequest<void>("/api/auth/forgot-password", {
    method: "POST",
    body: { email },
    allowEmpty: true,
  });
}

export async function resetPassword(token: string, newPassword: string): Promise<void> {
  await apiRequest<void>("/api/auth/reset-password", {
    method: "POST",
    body: { token, newPassword },
    allowEmpty: true,
  });
}

export function getAdminStats(
  token: string,
  from?: string,
  to?: string,
): Promise<AdminStats> {
  const query = from && to ? `?from=${from}&to=${to}` : "";
  return apiRequest<AdminStats>(`/api/admin/stats${query}`, { token });
}

export function getRevenueCsv(
  token: string,
  from: string,
  to: string,
): Promise<string> {
  return apiRequest<string>(
    `/api/admin/reports/revenue.csv?from=${from}&to=${to}`,
    { token, rawText: true },
  );
}

export function listAuditLogs(
  token: string,
  page = 0,
  size = 20,
): Promise<PageData<AuditLog>> {
  return apiRequest<PageData<AuditLog>>(
    `/api/admin/audit?page=${page}&size=${size}`,
    { token },
  );
}

export function getRevenueByTourCsv(
  token: string,
  from: string,
  to: string,
): Promise<string> {
  return apiRequest<string>(
    `/api/admin/reports/revenue-by-tour.csv?from=${from}&to=${to}`,
    { token, rawText: true },
  );
}

export function listAdminTours(
  token: string,
  page = 0,
  size = 50,
  filters: AdminTourFilters = {},
): Promise<PageData<AdminTour>> {
  return apiRequest<PageData<AdminTour>>(`/api/admin/tours?${buildAdminTourListQuery(page, size, filters)}`, {
    token,
  });
}

export function createAdminTour(token: string, input: TourInput): Promise<AdminTour> {
  return apiRequest<AdminTour>("/api/admin/tours", { method: "POST", token, body: input });
}

export function updateAdminTour(
  token: string,
  id: number,
  input: TourInput,
): Promise<AdminTour> {
  return apiRequest<AdminTour>(`/api/admin/tours/${id}`, {
    method: "PUT",
    token,
    body: input,
  });
}

export function deleteAdminTour(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/admin/tours/${id}`, {
    method: "DELETE",
    token,
    allowEmpty: true,
  });
}

/** Duration is optional, but when set it must be a whole number of days >= 1. */
export function tourDurationError(durationDays: string): string | null {
  const value = durationDays.trim();
  if (value === "") return null;
  const days = Number(value);
  return Number.isInteger(days) && days >= 1
    ? null
    : "Duration must be a whole number of at least 1 day.";
}

/** Every tour image URL must be an http(s) URL of at most 512 characters. */
export function validateTourImageUrls(imageUrls: string[]): string | null {
  for (const imageUrl of imageUrls) {
    const url = imageUrl.trim();
    if (url.length > 512) {
      return "Each image URL must be at most 512 characters.";
    }
    let parsed: URL;
    try {
      parsed = new URL(url);
    } catch {
      return `Image URL "${url}" must be a valid http(s) URL.`;
    }
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      return `Image URL "${url}" must be a valid http(s) URL.`;
    }
  }
  return null;
}

export function listDepartures(
  token: string,
  page = 0,
  size = 100,
): Promise<PageData<TourDeparture>> {
  return apiRequest<PageData<TourDeparture>>(
    `/api/tour-departures?page=${page}&size=${size}`,
    { token },
  );
}

export function createDeparture(
  token: string,
  input: DepartureInput,
): Promise<TourDeparture> {
  return apiRequest<TourDeparture>("/api/tour-departures", {
    method: "POST",
    token,
    body: input,
  });
}

export function updateDeparture(
  token: string,
  id: number,
  input: DepartureInput,
): Promise<TourDeparture> {
  return apiRequest<TourDeparture>(`/api/tour-departures/${id}`, {
    method: "PUT",
    token,
    body: input,
  });
}

export function deleteDeparture(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/tour-departures/${id}`, {
    method: "DELETE",
    token,
    allowEmpty: true,
  });
}

export function listPromotions(
  token: string,
  page = 0,
  size = 100,
  search?: string,
): Promise<PageData<Promotion>> {
  const suffix = search ? `&search=${encodeURIComponent(search)}` : "";
  return apiRequest<PageData<Promotion>>(`/api/promotions?page=${page}&size=${size}${suffix}`, { token });
}

export function createPromotion(token: string, input: PromotionInput): Promise<Promotion> {
  return apiRequest<Promotion>("/api/promotions", { method: "POST", token, body: input });
}

export function updatePromotion(
  token: string,
  id: number,
  input: PromotionInput,
): Promise<Promotion> {
  return apiRequest<Promotion>(`/api/promotions/${id}`, {
    method: "PUT",
    token,
    body: input,
  });
}

export function deletePromotion(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/promotions/${id}`, {
    method: "DELETE",
    token,
    allowEmpty: true,
  });
}

export function updateBookingStatus(
  token: string,
  id: number,
  status: string,
): Promise<Booking> {
  return apiRequest<Booking>(`/api/bookings/${id}`, {
    method: "PUT",
    token,
    body: { status },
  });
}

export function createPayment(
  token: string,
  input: { bookingId: number; paymentMethod: string; status?: string },
): Promise<Payment> {
  return apiRequest<Payment>("/api/payments", { method: "POST", token, body: input });
}

export function listDestination(token: string, page = 0, size = 100, search?: string): Promise<PageData<DestinationRow>> {
  const suffix = search ? `&search=${encodeURIComponent(search)}` : "";
  return apiRequest<PageData<DestinationRow>>(`/api/tourist-destinations?page=${page}&size=${size}${suffix}`, { token });
}

export function createDestination(token: string, input: DestinationInput): Promise<DestinationRow> {
  return apiRequest<DestinationRow>("/api/tourist-destinations", { method: "POST", token, body: input });
}

export function updateDestination(
  token: string,
  id: number,
  input: DestinationInput,
): Promise<DestinationRow> {
  return apiRequest<DestinationRow>(`/api/tourist-destinations/${id}`, {
    method: "PUT", token, body: input,
  });
}

export function deleteDestination(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/tourist-destinations/${id}`, {
    method: "DELETE", token, allowEmpty: true,
  });
}

export function listAccommodation(token: string, page = 0, size = 100): Promise<PageData<AccommodationRow>> {
  return apiRequest<PageData<AccommodationRow>>(`/api/accommodations?page=${page}&size=${size}`, { token });
}

export function createAccommodation(token: string, input: AccommodationInput): Promise<AccommodationRow> {
  return apiRequest<AccommodationRow>("/api/accommodations", { method: "POST", token, body: input });
}

export function updateAccommodation(
  token: string,
  id: number,
  input: AccommodationInput,
): Promise<AccommodationRow> {
  return apiRequest<AccommodationRow>(`/api/accommodations/${id}`, {
    method: "PUT", token, body: input,
  });
}

export function deleteAccommodation(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/accommodations/${id}`, {
    method: "DELETE", token, allowEmpty: true,
  });
}

export function listVehicle(token: string, page = 0, size = 100): Promise<PageData<VehicleRow>> {
  return apiRequest<PageData<VehicleRow>>(`/api/travel-vehicles?page=${page}&size=${size}`, { token });
}

export function createVehicle(token: string, input: VehicleInput): Promise<VehicleRow> {
  return apiRequest<VehicleRow>("/api/travel-vehicles", { method: "POST", token, body: input });
}

export function updateVehicle(token: string, id: number, input: VehicleInput): Promise<VehicleRow> {
  return apiRequest<VehicleRow>(`/api/travel-vehicles/${id}`, {
    method: "PUT", token, body: input,
  });
}

export function deleteVehicle(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/travel-vehicles/${id}`, {
    method: "DELETE", token, allowEmpty: true,
  });
}

export function listGuide(token: string, page = 0, size = 100): Promise<PageData<GuideRow>> {
  return apiRequest<PageData<GuideRow>>(`/api/tour-guides?page=${page}&size=${size}`, { token });
}

export function createGuide(token: string, input: GuideInput): Promise<GuideRow> {
  return apiRequest<GuideRow>("/api/tour-guides", { method: "POST", token, body: input });
}

export function updateGuide(token: string, id: number, input: GuideInput): Promise<GuideRow> {
  return apiRequest<GuideRow>(`/api/tour-guides/${id}`, {
    method: "PUT", token, body: input,
  });
}

export function deleteGuide(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/tour-guides/${id}`, {
    method: "DELETE", token, allowEmpty: true,
  });
}

export function listImage(token: string, page = 0, size = 100): Promise<PageData<ImageRow>> {
  return apiRequest<PageData<ImageRow>>(`/api/tour-images?page=${page}&size=${size}`, { token });
}

export function createImage(token: string, input: ImageInput): Promise<ImageRow> {
  return apiRequest<ImageRow>("/api/tour-images", { method: "POST", token, body: input });
}

export function updateImage(token: string, id: number, input: ImageInput): Promise<ImageRow> {
  return apiRequest<ImageRow>(`/api/tour-images/${id}`, {
    method: "PUT", token, body: input,
  });
}

export function deleteImage(token: string, id: number): Promise<void> {
  return apiRequest<void>(`/api/tour-images/${id}`, {
    method: "DELETE", token, allowEmpty: true,
  });
}
