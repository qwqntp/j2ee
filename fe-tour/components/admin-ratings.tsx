"use client";

import { useEffect, useState } from "react";
import { useAdminAccess } from "@/components/admin-gate";
import { publishFlash } from "@/lib/flash";
import {
  AdminEmptyState,
  AdminListPanel,
  AdminPageHeading,
  AdminStatusBadge,
  AdminTableRegion,
  AdminPagination,
} from "@/components/admin/admin-ui";
import { adminRatingsPageAfterDelete } from "@/lib/admin-ratings";
import { AdminConfirmDialog } from "@/components/admin/admin-confirm-dialog";
import { ApiError, deleteRating, listAdminRatings } from "@/lib/api";
import type { AdminTourRating } from "@/lib/types";

export function adminRatingDeleteConfirmation(
  rating: Pick<AdminTourRating, "tourId" | "accountUsername" | "comment">,
): { title: string; target: string; consequence: string; confirmLabel: string } {
  const comment = rating.comment?.trim() ?? "";
  const shown = comment.length > 160 ? `${comment.slice(0, 160)}…` : comment;
  return {
    title: "Delete rating?",
    target: `${rating.accountUsername} — tour ${rating.tourId}${shown ? `: ${shown}` : ""}`,
    consequence: "This permanently deletes the rating. It cannot be restored.",
    confirmLabel: "Delete rating",
  };
}

export function AdminRatings() {
  const { getSession } = useAdminAccess();
  const [ratings, setRatings] = useState<AdminTourRating[]>([]);
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [ratingToDelete, setRatingToDelete] = useState<AdminTourRating | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState("");
  const [tourId, setTourId] = useState("");
  const [draftStatus, setDraftStatus] = useState("");
  const [draftTourId, setDraftTourId] = useState("");
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [hasNext, setHasNext] = useState(false);

  useEffect(() => {
    let active = true;
    async function load() {
      setLoading(true);
      try {
        const session = await getSession();
        if (!active || !session) return;
        const result = await listAdminRatings(session.accessToken, page, 10, {
          status: status || undefined,
          tourId: tourId.trim() ? Number(tourId) : undefined,
        });
        if (!active) return;
        setRatings(result.content);
        setTotalPages(result.totalPages);
        setTotalElements(result.totalElements);
        setHasNext(result.hasNext);
        setError(null);
      } catch (err) {
        if (active) {
          setError(err instanceof ApiError ? err.message : "Could not load ratings. Try again.");
        }
      } finally {
        if (active) setLoading(false);
      }
    }
    void load();
    return () => { active = false; };
  }, [reloadKey, page, status, tourId, getSession]);

  async function remove(id: number) {
    setBusyId(id);
    setError(null);
    try {
      const session = await getSession();
      if (!session) return;
      await deleteRating(session.accessToken, id);
      publishFlash("Rating deleted.");
      const nextPage = adminRatingsPageAfterDelete(page, ratings.length);
      if (nextPage !== page) {
        setPage(nextPage);
      } else {
        setReloadKey((key) => key + 1);
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Could not delete the rating. Try again.");
    } finally {
      setBusyId(null);
    }
  }

  return (
    <div>
      <AdminPageHeading
        title="Tour ratings"
        description="Reviews are public as soon as travellers submit them — there is no moderation step. Delete a review to remove it."
        action={<button type="button" onClick={() => setReloadKey((key) => key + 1)} className="btn-secondary min-h-0 px-4 py-2 text-xs">Refresh</button>}
      />

      <form aria-label="Filter ratings" className="admin-filter-bar admin-toolbar mt-5"
        onSubmit={(event) => {
          event.preventDefault();
          setStatus(draftStatus);
          setTourId(draftTourId);
          setPage(0);
          setReloadKey((key) => key + 1);
        }}>
        <div className="admin-toolbar-row">
          <label className="admin-toolbar-control">Status
            <select className="field" value={draftStatus}
              onChange={(event) => setDraftStatus(event.target.value)}>
              <option value="">All statuses</option>
              <option value="APPROVED">APPROVED</option>
              <option value="REJECTED">REJECTED</option>
            </select>
          </label>
          <label className="admin-toolbar-control">Tour ID
            <input type="number" min={1} className="field" value={draftTourId}
              onChange={(event) => setDraftTourId(event.target.value)} />
          </label>
          <button type="submit" className="btn-secondary min-h-0 px-4 py-2 text-xs">Apply</button>
        </div>
      </form>

      {error ? <p role="alert" className="admin-notice mt-5 text-sm text-terracotta">{error}</p> : null}

      <AdminListPanel busy={loading} >
        {!loading && ratings.length === 0 ? (
          <AdminEmptyState title="No ratings yet" description="Ratings appear here after travellers submit them." />
        ) : (
          <AdminTableRegion label="Tour ratings">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-line text-muted">
                <tr>
                  <th scope="col" className="font-semibold">Tour</th>
                  <th scope="col" className="font-semibold">Author</th>
                  <th scope="col" className="font-semibold">Score</th>
                  <th scope="col" className="font-semibold">Comment</th>
                  <th scope="col" className="font-semibold">Status</th>
                  <th scope="col" className="font-semibold">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {ratings.map((rating) => (
                  <tr key={rating.id}>
                    <td className="px-3 py-3">Tour {rating.tourId}</td>
                    <td className="px-3 py-3">{rating.accountUsername}</td>
                    <td className="px-3 py-3 tabular-nums">{rating.rating}/5</td>
                    <td className="max-w-xs px-3 py-3 text-muted">{rating.comment ?? "—"}</td>
                    <td className="px-3 py-3">
                      <AdminStatusBadge
                        tone={rating.status === "APPROVED" ? "positive"
                          : rating.status === "REJECTED" ? "danger" : "neutral"}
                      >
                        {rating.status}
                      </AdminStatusBadge>
                    </td>
                    <td className="px-3 py-3">
                      <div className="flex flex-wrap gap-2">
                        <button type="button" disabled={busyId !== null}
                          onClick={() => setRatingToDelete(rating)}
                          className="btn-secondary min-h-0 px-3 py-1 text-xs text-terracotta">Delete</button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </AdminTableRegion>
        )}
      </AdminListPanel>
      <AdminPagination page={page} totalPages={totalPages} totalElements={totalElements}
        hasNext={hasNext} loading={loading} onPageChange={setPage} />
      {ratingToDelete ? (
        <AdminConfirmDialog
          {...adminRatingDeleteConfirmation(ratingToDelete)}
          onDismiss={() => setRatingToDelete(null)}
          onConfirm={() => { if (ratingToDelete) void remove(ratingToDelete.id); }}
        />
      ) : null}
    </div>
  );
}
