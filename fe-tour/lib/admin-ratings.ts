/** Page to show after deleting a row: step back when the page emptied. */
export function adminRatingsPageAfterDelete(page: number, itemsOnPage: number): number {
  return page > 0 && itemsOnPage <= 1 ? page - 1 : page;
}
