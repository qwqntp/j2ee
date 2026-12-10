import type { ProfileFormValues } from "@/lib/profile";

export function hasProfileChanges(saved: ProfileFormValues, values: ProfileFormValues): boolean {
  return (Object.keys(saved) as (keyof ProfileFormValues)[]).some(
    (key) => saved[key] !== values[key],
  );
}

export function profileInitials(name: string, username: string): string {
  const parts = (name.trim() || username.trim()).split(/\s+/).filter(Boolean);
  return (parts.length > 1 ? parts[0][0] + parts[parts.length - 1][0] : parts[0]?.[0] ?? "?").toUpperCase();
}
