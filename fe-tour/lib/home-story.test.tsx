import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { HomeStory } from "@/components/home-story";
import { destinations } from "@/lib/editorial";

describe("homepage destination story", () => {
  it("renders the existing destination descriptions and images without requiring JavaScript", () => {
    const html = renderToStaticMarkup(<HomeStory />);

    for (const destination of destinations) {
      expect(html).toContain(destination.name);
      expect(html).toContain(destination.description);
      expect(html).toContain(destination.alt.replaceAll("'", "&#x27;"));
    }
  });
});
