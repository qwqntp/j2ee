export type AdminTourSort = "newest" | "oldest" | "nameAsc" | "nameDesc";

export type AdminTourFilters = {
  q?: string;
  status?: string;
  sort?: AdminTourSort | string;
};

export function buildAdminTourListQuery(page: number, size: number, filters: AdminTourFilters): string {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  const q = filters.q?.trim();
  if (q) params.set("q", q);
  if (filters.status) params.set("status", filters.status);
  if (filters.sort) params.set("sort", filters.sort);
  return params.toString();
}
