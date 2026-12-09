"use client";

import { useRef, useState } from "react";
import { TourImage } from "@/components/tour-image";
import { galleryIndex } from "@/lib/tour-detail";
import "./tour-gallery.module.css";

const styles = new Proxy({} as Record<string, string>, { get: (_, key) => String(key) });

export function TourGallery({ images, fallback, name, caption }: { images: string[]; fallback: string | null; name: string; caption?: string }) {
  const pictures = images.length ? images : fallback ? [fallback] : [];
  const [index, setIndex] = useState(0);
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement | null>(null);

  function open(index: number, button: HTMLButtonElement) {
    trigger.current = button;
    setIndex(index);
    dialog.current?.showModal();
  }

  function move(direction: number) {
    setIndex((current) => galleryIndex(current, direction, pictures.length));
  }

  if (!pictures.length) return <div className={styles.placeholder}><TourImage src={null} alt={name} /></div>;

  return (
    <div className="tour-gallery-scope">
      <div className={`${styles.grid} ${pictures.length === 1 ? styles.single : ""}`}>
        {pictures.slice(0, 3).map((src, i) => (
          <button key={`${src}-${i}`} type="button" className={styles.imageButton}
            onClick={(event) => open(i, event.currentTarget)} aria-label={`Open photo ${i + 1} of ${pictures.length}`}>
            <TourImage src={src} fallbackSrc={fallback} alt="" eager={i === 0} className={styles.image} />
            {i === 0 && <span className={styles.galleryLabel}>View photos <span aria-hidden="true">({pictures.length})</span></span>}
          </button>
        ))}
      </div>
      {caption && <p className={styles.caption}>{caption}</p>}
      <dialog ref={dialog} data-lenis-prevent className={styles.viewer} aria-label={`${name} photo gallery`}
        onClose={() => trigger.current?.focus()}
        onKeyDown={(event) => {
          if (event.key === "ArrowRight") { event.preventDefault(); move(1); }
          if (event.key === "ArrowLeft") { event.preventDefault(); move(-1); }
        }}>
        <div className={styles.viewerBar}>
          <span aria-live="polite">{index + 1} / {pictures.length}</span>
          <button type="button" onClick={() => dialog.current?.close()} className={styles.control}>Close</button>
        </div>
        <div className={styles.viewerContent}>
          {pictures.length > 1 && <button type="button" onClick={() => move(-1)} className={styles.control} aria-label="Previous photo">‹</button>}
          <TourImage key={index} src={pictures[index]} fallbackSrc={fallback} alt={`${name}, photo ${index + 1} of ${pictures.length}`} eager className={styles.viewerImage} />
          {pictures.length > 1 && <button type="button" onClick={() => move(1)} className={styles.control} aria-label="Next photo">›</button>}
        </div>
      </dialog>
    </div>
  );
}
