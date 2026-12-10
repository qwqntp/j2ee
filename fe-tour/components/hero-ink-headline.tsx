"use client";

import { useId } from "react";

const INK_SHAPES = [
  "M0-19L6-17L11-20L15-14L21-12L20-6L24-1L20 4L21 10L15 12L12 18L6 16L1 21L-4 17L-10 19L-13 13L-19 12L-18 6L-23 2L-19-3L-21-9L-15-11L-13-17L-7-16L-3-20Z",
  "M-2-18L4-21L9-16L15-18L18-12L23-8L19-3L22 3L17 7L17 13L11 13L7 19L2 16L-4 19L-8 14L-14 15L-15 9L-21 6L-17 1L-20-5L-14-8L-14-14L-8-13L-5-18Z",
  "M-4-17L2-20L8-18L12-13L19-13L18-7L23-3L19 2L21 8L15 10L13 17L7 15L2 20L-3 16L-9 18L-12 12L-18 11L-17 5L-22 1L-18-4L-20-10L-14-12L-12-17L-7-15Z",
] as const;

type Bloom = {
  cx: number;
  cy: number;
  from: number;
  to: number;
  driftX: number;
  driftY: number;
  duration: number;
  delay: number;
  rotation: number;
};

const LINE_BLOOMS: Bloom[][] = [
  [
    { cx: 13, cy: 55, from: 0.12, to: 4.6, driftX: 5, driftY: -3, duration: 1.22, delay: 0.02, rotation: -14 },
    { cx: 49, cy: 45, from: 0.09, to: 5.1, driftX: -3, driftY: 4, duration: 1.32, delay: 0.09, rotation: 9 },
    { cx: 86, cy: 53, from: 0.14, to: 4.8, driftX: 4, driftY: 2, duration: 1.26, delay: 0.05, rotation: -6 },
  ],
  [
    { cx: 16, cy: 48, from: 0.1, to: 4.9, driftX: -4, driftY: -2, duration: 1.28, delay: 0.06, rotation: 11 },
    { cx: 52, cy: 56, from: 0.13, to: 4.7, driftX: 3, driftY: 4, duration: 1.2, delay: 0, rotation: -9 },
    { cx: 87, cy: 47, from: 0.09, to: 5.2, driftX: 5, driftY: 1, duration: 1.34, delay: 0.1, rotation: 6 },
  ],
];

export function HeroInkHeadline({ lines }: { lines: string[] }) {
  const rawId = useId().replace(/[^a-zA-Z0-9_-]/g, "");
  const gradientId = `hero-ink-gradient-${rawId}`;
  const maskIds = lines.map((_, index) => `hero-ink-mask-${rawId}-${index}`);

  return (
    <h1 className="home-hero-headline mt-6 font-display text-5xl leading-[0.98] tracking-tight text-white sm:text-6xl lg:text-7xl">
      <svg className="home-hero-ink-defs" aria-hidden="true" focusable="false">
        <defs>
          <radialGradient id={gradientId} cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor="white" />
            <stop offset="58%" stopColor="white" stopOpacity="0.98" />
            <stop offset="82%" stopColor="white" stopOpacity="0.6" />
            <stop offset="100%" stopColor="white" stopOpacity="0" />
          </radialGradient>

          {maskIds.map((maskId, lineIndex) => (
            <mask
              key={maskId}
              id={maskId}
              maskUnits="userSpaceOnUse"
              maskContentUnits="userSpaceOnUse"
              x="0"
              y="0"
              width="0"
              height="0"
            >
              <g className="home-hero-ink-scale">
                <rect width="100" height="100" fill="black" />
                {LINE_BLOOMS[lineIndex % LINE_BLOOMS.length].map((bloom, bloomIndex) => (
                <g key={bloomIndex} transform={`translate(${bloom.cx} ${bloom.cy})`}>
                  <g
                    className="home-hero-ink-bloom"
                    data-ink-start={bloom.from}
                    data-ink-end={bloom.to}
                    data-ink-x={bloom.driftX}
                    data-ink-y={bloom.driftY}
                    data-ink-duration={bloom.duration}
                    data-ink-delay={bloom.delay}
                    transform={`scale(${bloom.from})`}
                  >
                    <path
                      d={INK_SHAPES[bloomIndex % INK_SHAPES.length]}
                      fill={`url(#${gradientId})`}
                      transform={`rotate(${bloom.rotation})`}
                    />
                    <path
                      d={INK_SHAPES[(bloomIndex + 1) % INK_SHAPES.length]}
                      fill={`url(#${gradientId})`}
                      transform={`rotate(${-bloom.rotation}) scale(0.82)`}
                    />
                  </g>
                </g>
              ))}
                <rect
                  className="home-hero-ink-flood"
                  width="100"
                  height="100"
                  fill="white"
                  opacity="0"
                />
              </g>
            </mask>
          ))}
        </defs>
      </svg>

      {lines.map((line, lineIndex) => {
        const maskUrl = `url(#${maskIds[lineIndex]})`;
        return (
          <span className="home-hero-line" key={lineIndex}>
            <span className="home-hero-ink" data-ink-mask={maskUrl}>
              {line}
            </span>
            {lineIndex < lines.length - 1 ? " " : null}
          </span>
        );
      })}
    </h1>
  );
}
