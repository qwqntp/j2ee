/** Put interactive notifications inside the active modal, where they are not inert. */
export function toastHostTarget(document: Document): HTMLElement {
  const modals = Array.from(document.querySelectorAll<HTMLDialogElement>("dialog:modal"));
  return modals.reverse().find((modal) => modal.contains(document.activeElement))
    ?? modals[0]
    ?? document.body;
}
