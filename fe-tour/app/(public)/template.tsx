"use client";

import { motion } from "motion/react";
import { MOTION_DURATION, MOTION_EASE } from "@/lib/motion/config";

export default function PublicTemplate({ children }: { children: React.ReactNode }) {
  return (
    <motion.div
      className="motion-page"
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: MOTION_DURATION.page, ease: MOTION_EASE }}
    >
      {children}
    </motion.div>
  );
}
