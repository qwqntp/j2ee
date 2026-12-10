type Relations = {
  accommodationId: number | null;
  tourGuideId: number | null;
  promotionId: number | null;
  destinationIds: number[];
  vehicleIds: number[];
};

/** Converts selector values into the IDs accepted by TourInput. */
export function toTourRelationIds(form: Relations): {
  accommodationId: number | undefined;
  tourGuideId: number | undefined;
  promotionId: number | undefined;
  destinationIds: number[];
  vehicleIds: number[];
} {
  return {
    accommodationId: form.accommodationId ?? undefined,
    tourGuideId: form.tourGuideId ?? undefined,
    promotionId: form.promotionId ?? undefined,
    destinationIds: form.destinationIds,
    vehicleIds: form.vehicleIds,
  };
}
