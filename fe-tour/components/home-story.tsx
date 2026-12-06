import Link from "next/link";
import { Photo } from "@/components/photo";
import { destinations } from "@/lib/editorial";

export function HomeStory() {
  return (
    <section id="destinations" className="home-story" aria-labelledby="home-story-title">
      <div className="shell home-story-heading reveal">
        <p className="eyebrow">Destinations</p>
        <h2 id="home-story-title" className="font-display">
          Four places worth slowing down for.
        </h2>
        <p>Start with the landscape. Each of these regions rewards a little more time than the guidebook allows.</p>
        <Link className="home-story-link" href="/tours">See all journeys <span aria-hidden="true">→</span></Link>
      </div>
      <div className="home-story-chapters shell">
        {destinations.map((destination) => (
          <article className="home-story-chapter" key={destination.name}>
            <div className="home-story-image">
              <Photo src={destination.image} alt={destination.alt} sizes="(min-width: 1024px) 60vw, 100vw" />
            </div>
            <div className="home-story-text home-stagger">
              <p className="home-region">{destination.region}</p>
              <h3 className="font-display">{destination.name}</h3>
              <p>{destination.description}</p>
            </div>
          </article>
        ))}
      </div>
    </section>
  );
}
