import { revalidateTag } from "next/cache";
import { API_BASE_URL } from "../../../lib/api-base";
import { parseTourCacheTags } from "../../../lib/tour-cache";

// Admin mutations are client-side calls to the Spring API, so this Route
// Handler is the server boundary that can call revalidateTag. `updateTag` is
// Server Action only; { expire: 0 } makes the next reload a fresh cache miss.
// The route never trusts a caller's role claim: it validates the bearer token
// against GET /api/auth/me and requires ROLE_ADMIN.
export async function POST(request: Request) {
  let payload: unknown;
  try {
    payload = await request.json();
  } catch {
    return Response.json({ revalidated: false, message: "Invalid JSON body." }, { status: 400 });
  }

  const tags = parseTourCacheTags(payload);
  if (tags === null) {
    return Response.json({ revalidated: false, message: "Invalid tourId." }, { status: 400 });
  }

  const authorization = request.headers.get("authorization") ?? "";
  const bodyToken = typeof payload === "object" && payload !== null
    ? (payload as { token?: unknown }).token
    : undefined;
  const token = authorization.startsWith("Bearer ")
    ? authorization.slice("Bearer ".length).trim()
    : typeof bodyToken === "string" ? bodyToken : "";
  if (!token) {
    return Response.json({ revalidated: false, message: "Authentication required." }, { status: 401 });
  }

  let meResponse: Response;
  try {
    meResponse = await fetch(`${API_BASE_URL}/api/auth/me`, {
      method: "GET",
      headers: { Accept: "application/json", Authorization: `Bearer ${token}` },
      cache: "no-store",
    });
  } catch {
    return Response.json({ revalidated: false, message: "Auth service unavailable." }, { status: 503 });
  }

  if (meResponse.status === 401 || meResponse.status === 403) {
    return Response.json({ revalidated: false, message: "Not authorized." }, { status: meResponse.status });
  }
  if (!meResponse.ok) {
    return Response.json({ revalidated: false, message: "Auth check failed." }, { status: 502 });
  }

  const envelope = await meResponse.json().catch(() => null) as
    | { data?: { roleName?: unknown } }
    | null;
  if (envelope?.data?.roleName !== "ROLE_ADMIN") {
    return Response.json({ revalidated: false, message: "Admin role required." }, { status: 403 });
  }

  for (const tag of tags) {
    revalidateTag(tag, { expire: 0 });
  }
  return Response.json({ revalidated: true, tags });
}
