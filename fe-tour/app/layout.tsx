import type { Metadata } from "next";
import { Dancing_Script, Inter, Playfair_Display } from "next/font/google";
import { FlashToast } from "@/components/flash-toast";
import "lenis/dist/lenis.css";
import "./globals.css";
import "./motion.css";

const inter = Inter({
  subsets: ["latin", "vietnamese"],
  variable: "--font-inter",
  display: "swap",
});

const playfair = Playfair_Display({
  subsets: ["latin", "vietnamese"],
  variable: "--font-playfair",
  display: "swap",
  weight: ["400", "500", "600", "700"],
  style: ["normal", "italic"],
});

const dancingScript = Dancing_Script({
  subsets: ["latin", "vietnamese"],
  variable: "--font-dancing",
  display: "swap",
  weight: "600",
});

export const metadata: Metadata = {
  title: {
    default: "Hành Trình — Vietnam, unhurried",
    template: "%s · Hành Trình",
  },
  description:
    "Small-group journeys across Vietnam, built around local guides, quieter roads and enough time to stay awhile.",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en" suppressHydrationWarning className={`${inter.variable} ${playfair.variable} ${dancingScript.variable} h-full`}>
      <body className="flex min-h-full flex-col bg-ivory text-charcoal antialiased">
        <script
          dangerouslySetInnerHTML={{
            __html:
              "document.documentElement.classList.add('motion-js');window.setTimeout(function(){if(!window.__motionReady&&document.getElementsByClassName('storefront').length)document.documentElement.classList.add('motion-fallback')},4000);",
          }}
        />
        {children}
        <FlashToast />
      </body>
    </html>
  );
}
