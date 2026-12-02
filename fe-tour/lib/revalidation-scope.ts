// Only the mutation helpers whose result can change a cached public tour page
// invalidate the Next.js cache. Customer booking/payment/profile mutations and
// unrelated admin CRUD (accounts, promotions, invoices, refunds, ...) never do.
// Keep this list explicit: adding an unrelated path here would cause spurious
// 403 warnings from the admin-only revalidation route and delay user checkout.
const CORE_MUTATIONS: ReadonlyArray<readonly [string, RegExp]> = [
  ["POST", /^\/api\/admin\/tours$/],
  ["PUT", /^\/api\/admin\/tours\/[0-9]+$/],
  // Backend supports DELETE /api/admin/tours/{id}; there is no FE helper for it
  // yet, but its result would change the cached public tour page.
  ["DELETE", /^\/api\/admin\/tours\/[0-9]+$/],
  ["POST", /^\/api\/tour-departures$/],
  ["PUT", /^\/api\/tour-departures\/[0-9]+$/],
  ["DELETE", /^\/api\/tour-departures\/[0-9]+$/],
  ["POST", /^\/api\/admin\/uploads$/],
  ["PUT", /^\/api\/admin\/ratings\/[0-9]+$/],
  ["DELETE", /^\/api\/admin\/ratings\/[0-9]+$/],
];

const CATALOGUE_RESOURCES = [
  "tourist-destinations",
  "accommodations",
  "travel-vehicles",
  "tour-guides",
  "tour-images",
] as const;

const CATALOGUE_MUTATIONS: ReadonlyArray<readonly [string, RegExp]> =
  CATALOGUE_RESOURCES.flatMap((resource) => [
    ["POST", new RegExp(`^/api/${resource}$`)],
    ["PUT", new RegExp(`^/api/${resource}/[0-9]+$`)],
    ["DELETE", new RegExp(`^/api/${resource}/[0-9]+$`)],
  ] as Array<readonly [string, RegExp]>);

const SCOPED_MUTATIONS = [...CORE_MUTATIONS, ...CATALOGUE_MUTATIONS];

export function shouldRevalidateAfterMutation(method: string, path: string): boolean {
  const cleanPath = path.split("?")[0];
  return SCOPED_MUTATIONS.some(([allowedMethod, pattern]) =>
    allowedMethod === method && pattern.test(cleanPath));
}
