export type MotionEnvironment = {
  reducedMotion: boolean;
  coarsePointer: boolean;
};

export function shouldEnableSmoothScroll({
  reducedMotion,
  coarsePointer,
}: MotionEnvironment): boolean {
  return !reducedMotion && !coarsePointer;
}

// Keep in sync with the --motion-* tokens in app/motion.css.
export const MOTION_DURATION = {
  fast: 0.25,
  normal: 0.4,
  editorial: 0.65,
  cinematic: 0.9,
  page: 0.3,
} as const;

export const MOTION_EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];
