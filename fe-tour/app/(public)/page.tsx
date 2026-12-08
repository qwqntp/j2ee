import Link from "next/link";
import { connection } from "next/server";
import { Suspense } from "react";
import { EmptyState } from "@/components/empty-state";
import { HeroInkHeadline } from "@/components/hero-ink-headline";
import { IconArrowRight, IconSearch } from "@/components/icons";
import { HomeStory } from "@/components/home-story";
import { Photo } from "@/components/photo";
import { SectionHeading } from "@/components/section-heading";
import { TourGridSkeleton } from "@/components/skeleton";
import { TourCard } from "@/components/tour-card";
import { travelNotes, trustReasons } from "@/lib/editorial";
import { loadFeaturedTours } from "@/lib/tours";

export default function HomePage() {
  return (
    <div className="home-editorial">
      <section className="home-hero relative isolate overflow-hidden bg-forest">
        <div className="home-hero-background absolute inset-0">
          <div className="home-hero-kenburns absolute inset-0">
            <Photo
              src="/images/hero-lan-ha.jpg"
              alt="Limestone islands rising from the green water of Lan Ha Bay"
              className="absolute inset-0 h-full w-full home-hero-photo"
              eager
            />
          </div>
          <div className="home-hero-atmosphere absolute inset-0" aria-hidden="true" />
        </div>
        <div className="home-hero-shade absolute inset-0" aria-hidden="true" />

        <div className="home-hero-content shell relative flex min-h-[620px] flex-col justify-end py-16 sm:min-h-[680px] sm:py-20 lg:min-h-[740px]">
          <div className="home-hero-copy max-w-3xl">
            <p className="eyebrow text-white">Vietnam, unhurried</p>
            <HeroInkHeadline lines={["Travel deeper", "than the guidebook."]} />
            <p className="mt-6 max-w-xl text-lg leading-8 text-ivory/85">
              Small-group journeys through Vietnam&apos;s quiet corners — limestone bays,
              lantern-lit lanes and mountain villages — with time to actually be there.
            </p>

            <form
              action="/tours"
              method="get"
              role="search"
              className="mt-8 flex w-full max-w-xl flex-col gap-2 sm:flex-row"
            >
              <label htmlFor="hero-keyword" className="sr-only">
                Search journeys
              </label>
              <div className="relative flex-1">
                <IconSearch className="pointer-events-none absolute left-4 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
                <input
                  id="hero-keyword"
                  name="keyword"
                  type="search"
                  maxLength={100}
                  placeholder="Where would you like to go?"
                  className="min-h-12 w-full rounded-[3px] border border-transparent bg-ivory py-3 pl-11 pr-4 text-sm text-charcoal outline-none placeholder:text-muted/70 focus:border-forest focus:ring-1 focus:ring-forest/20"
                />
              </div>
              <button type="submit" className="btn-light shrink-0">
                Find a journey
                <IconArrowRight className="h-4 w-4" />
              </button>
            </form>

            <ul className="mt-8 flex flex-wrap gap-x-6 gap-y-2 text-xs font-medium text-ivory/75">
              <li>Small groups</li>
              <li>Local guides</li>
              <li>Thoughtful pacing</li>
            </ul>
          </div>

          <a href="#introduction" className="home-hero-caption home-scroll-cue">
            Scroll to explore <span aria-hidden="true">↓</span>
          </a>
        </div>
      </section>

      <section id="introduction" className="home-introduction shell">
        <div className="home-intro-copy home-stagger">
          <p className="eyebrow text-forest">Why Hành Trình</p>
          <h2 className="font-display">The details are the trip.</h2>
          <p>We plan around people and places, not a checklist. Fewer stops, longer stays, and a guide who knows when to tell a story — and when to let the view speak.</p>
        </div>
        <div className="home-intro-image home-image-reveal">
          <Photo src="/images/destination-lan-ha.jpg" alt="Limestone karsts rising from the green water of Lan Ha Bay" sizes="(min-width: 768px) 45vw, 100vw" />
        </div>
      </section>

      <HomeStory />

      <section id="experiences" className="home-experiences shell py-20 sm:py-24">
        <SectionHeading
          eyebrow="Curated experiences"
          title="Journeys we know by heart."
          description="A small collection of routes we run ourselves, each with room left in the schedule."
          action={{ href: "/tours", label: "View all journeys" }}
          className="reveal"
        />

        <div className="mt-10">
          <Suspense fallback={<TourGridSkeleton />}>
            <FeaturedJourneys />
          </Suspense>
        </div>
      </section>

      <section id="stories" className="home-stories bg-white/50">
        <div className="shell py-20 sm:py-24">
          <SectionHeading
            eyebrow="Travel notes"
            title="Notes from the road."
            description="A few things we have learned about moving slowly through Vietnam."
            action={{ href: "/tours", label: "Explore the collection" }}
            className="reveal"
          />

          <div className="mt-10 grid gap-8 md:grid-cols-3">
            {travelNotes.map((note) => (
              <Link key={note.title} href="/tours" className="group flex h-full flex-col reveal">
                <div className="home-image-reveal relative aspect-[3/2] overflow-hidden rounded-[3px] bg-sage/20">
                  <Photo
                    src={note.image}
                    alt={note.alt}
                    sizes="(min-width: 768px) 33vw, 100vw"
                    className="absolute inset-0 h-full w-full transition-transform duration-700 group-hover:scale-[1.03]"
                  />
                </div>
                <p className="mt-4 text-[10px] font-semibold uppercase tracking-[0.18em] text-terracotta">
                  {note.category}
                </p>
                <h3 className="mt-2 font-display text-2xl leading-tight tracking-tight text-charcoal transition-colors group-hover:text-forest">
                  {note.title}
                </h3>
                <p className="mt-2 text-sm leading-6 text-muted">{note.excerpt}</p>
                <span className="mt-auto inline-flex items-center gap-2 pt-4 text-sm font-medium text-forest">
                  Find journeys
                  <IconArrowRight className="h-4 w-4 transition-transform group-hover:translate-x-1" />
                </span>
              </Link>
            ))}
          </div>
        </div>
      </section>

      <section id="why" className="home-why bg-white/50">
        <div className="shell py-20 sm:py-24">
          <div className="grid gap-12 lg:grid-cols-[0.9fr_1.1fr] lg:gap-20 reveal">
            <div>
              <p className="eyebrow text-forest">Why Hành Trình</p>
              <h2 className="mt-3 font-display text-4xl leading-[1.05] tracking-tight text-charcoal sm:text-5xl">
                Why Hành Trình
              </h2>
              <p className="mt-8 border-l-2 border-terracotta pl-4 text-sm leading-6 text-charcoal">
                Every journey is planned and run by our own team in Vietnam. No call centres, no
                invented reviews.
              </p>
            </div>

            <div className="grid gap-x-10 gap-y-8 sm:grid-cols-2">
              {trustReasons.map((reason) => (
                <div key={reason.title} className="border-t border-line pt-5">
                  <p className="text-xs font-semibold tracking-[0.16em] text-terracotta">
                    {reason.number}
                  </p>
                  <h3 className="mt-2 font-display text-xl tracking-tight">{reason.title}</h3>
                  <p className="mt-2 text-sm leading-6 text-muted">{reason.copy}</p>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>

      <section className="shell py-20 sm:py-28">
        <figure className="mx-auto max-w-4xl text-center reveal">
          <div className="mx-auto h-px w-16 bg-terracotta" />
          <blockquote className="mt-8 text-balance font-display text-3xl leading-[1.15] tracking-tight text-charcoal sm:text-5xl">
            “The best moments in Vietnam are the ones no itinerary can schedule.”
          </blockquote>
          <figcaption className="mt-6 text-[10px] font-semibold uppercase tracking-[0.18em] text-muted">
            The Hành Trình team
          </figcaption>
        </figure>
      </section>

      <section className="shell pb-20 sm:pb-24">
        <div className="relative isolate overflow-hidden rounded-[4px] bg-forest reveal">
          <Photo
            src="/images/cta-phu-quoc.jpg"
            alt="Aerial view of the pale sand and turquoise water at Kem Beach, Phú Quốc"
            className="absolute inset-0 h-full w-full"
          />
          <div className="absolute inset-0 bg-forest/65" />
          <div className="relative max-w-2xl px-6 py-16 sm:px-12 sm:py-20">
            <p className="eyebrow text-sage">Start with a conversation</p>
            <h2 className="mt-3 font-display text-4xl leading-[1.05] tracking-tight text-white sm:text-5xl">
              Tell us how you like to travel.
            </h2>
            <p className="mt-4 max-w-xl leading-7 text-ivory/80">
              Browse the collection for inspiration, or write to us with the kind of trip you have
              in mind. We will help you find the right pace.
            </p>
            <div className="mt-8 flex flex-wrap gap-3">
              <Link href="/tours" className="btn-light">
                Browse journeys
                <IconArrowRight className="h-4 w-4" />
              </Link>
              <a href="mailto:hello@hanhtrinh.example" className="btn-ghost-light">
                Email us
              </a>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
}

async function FeaturedJourneys() {
  await connection();

  const tours = await loadFeaturedTours();

  if (tours.length === 0) {
    return (
      <EmptyState
        title="New journeys are being mapped."
        description="There are no published journeys just yet. Check back soon, or write to us and we will help you plan."
        action={{ href: "/tours", label: "Browse all journeys" }}
      />
    );
  }

  return (
    <>
      <div className="home-tour-grid grid gap-x-6 gap-y-12 sm:grid-cols-2 lg:grid-cols-3">
        {tours.map((tour) => (
          <TourCard key={tour.id} tour={tour} />
        ))}
      </div>
    </>
  );
}
