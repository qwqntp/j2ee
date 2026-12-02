// Shared backend origin for the API client and the server-side revalidation
// route handler, so both call exactly the same Spring API.
export const API_BASE_URL = (
  process.env.API_URL ||
  process.env.NEXT_PUBLIC_API_URL ||
  "http://localhost:8080"
).replace(/\/$/, "");
