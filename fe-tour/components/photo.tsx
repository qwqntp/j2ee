import Image from "next/image";

type Props = {
  src: string;
  alt: string;
  className?: string;
  eager?: boolean;
  sizes?: string;
};

export function Photo({ src, alt, className, eager = false, sizes = "100vw" }: Props) {
  return (
    <Image
      src={src}
      alt={alt}
      fill
      sizes={sizes}
      preload={eager}
      className={`object-cover ${className ?? ""}`}
    />
  );
}
