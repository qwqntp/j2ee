import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { Pagination } from "../components/pagination";

const hrefFor = (page: number) => `/tours?page=${page}`;

function render(page: number, totalPages: number, hasNext = true) {
  return renderToStaticMarkup(
    <Pagination page={page} totalPages={totalPages} hasPrevious={page > 0} hasNext={hasNext} hrefFor={hrefFor} />,
  );
}

describe("storefront pagination label", () => {
  it("clamps an out-of-range page to the last page instead of showing Page 1000 of 8", () => {
    const html = render(999, 8, false);
    expect(html).toContain("Page 8 of 8");
    expect(html).not.toContain("Page 1000 of 8");
    expect(html).toContain('href="/tours?page=6"');
  });

  it("keeps in-range labels and links unchanged", () => {
    const html = render(1, 8);
    expect(html).toContain("Page 2 of 8");
    expect(html).toContain('href="/tours?page=0"');
    expect(html).toContain('href="/tours?page=2"');
  });

  it("renders nothing for a single page", () => {
    expect(render(0, 1, false)).toBe("");
    expect(render(999, 1, false)).toBe("");
  });
});
