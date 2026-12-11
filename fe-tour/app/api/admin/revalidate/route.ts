import { revalidateTag } from "next/cache";
import { NextResponse } from "next/server";

const BASE_URL = (
  process.env.API_URL ||
  process.env.NEXT_PUBLIC_API_URL ||
  "http://localhost:8080"
).replace(/\/$/, "");

/**
 * Same-origin revalidation: the access_token cookie is scoped to /api, so this
 * handler receives it while a Server Action under /admin would not.
 */
export async function POST(request: Request) {
  let tourId: number | null = null;
  try {
    const body = await request.json() as { tourId?: number };
    if (body.tourId !== undefined && Number.isInteger(body.tourId)) tourId = body.tourId;
  } catch {
    // An empty body is valid: revalidate only the catalogue tag.
  }

  let identity: Response;
  try {
    const authorization = request.headers.get("authorization");
    // A Bearer token here is a purpose=revalidate token minted by
    // POST /api/auth/revalidate-token. Only the purpose-scoped identity
    // endpoint accepts it; /api/auth/me correctly rejects that purpose.
    // Without Authorization, fall back to the cookie-authenticated /me check.
    const identityPath = authorization ? "/api/auth/revalidate-identity" : "/api/auth/me";
    identity = await fetch(`${BASE_URL}${identityPath}`, {
      headers: {
        Accept: "application/json",
        ...(authorization
          ? { Authorization: authorization }
          : { Cookie: request.headers.get("cookie") ?? "" }),
      },
      cache: "no-store",
    });
  } catch {
    return NextResponse.json({ message: "Identity service unavailable" }, { status: 503 });
  }

  if (!identity.ok) {
    return identity.status === 403
      ? NextResponse.json({ message: "Access denied" }, { status: 403 })
      : NextResponse.json({ message: "Authentication required" }, { status: 401 });
  }

  let account: { roleName?: string } | null = null;
  try {
    const envelope = await identity.json() as { data?: { roleName?: string } };
    account = envelope.data ?? null;
  } catch {
    return NextResponse.json({ message: "Invalid identity response" }, { status: 502 });
  }

  if (account?.roleName !== "ROLE_ADMIN") {
    return NextResponse.json({ message: "Access denied" }, { status: 403 });
  }

  revalidateTag("tours", { expire: 0 });
  if (tourId !== null) revalidateTag(`tour-${tourId}`, { expire: 0 });
  return NextResponse.json({ revalidated: true, tourId });
}
