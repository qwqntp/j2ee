"use client";

import Link from "next/link";

export default function ToursError({ reset }: { error: Error & { digest?: string }; reset: () => void }) {
  return (
    <section className="shell py-20" role="alert">
      <h1 className="font-display text-4xl text-charcoal">Journeys are unavailable.</h1>
      <p className="mt-4 max-w-xl leading-7 text-muted">
        The collection could not be loaded. Try again, or return to the homepage.
      </p>
      <div className="mt-6 flex flex-wrap gap-3">
        <button type="button" onClick={reset} className="btn-primary">Try again</button>
        <Link href="/" className="btn-secondary">Home</Link>
      </div>
    </section>
  );
}
