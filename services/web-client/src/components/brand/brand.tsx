import { useId } from "react"
import { cva, type VariantProps } from "class-variance-authority"
import { cn } from "cn"
import { BRAND } from "@/config/brand"

const logoSizeVariants = cva("shrink-0 shadow-sm", {
  variants: {
    size: {
      sm: "size-8 rounded-lg",
      md: "size-9 rounded-xl",
      lg: "size-12 rounded-2xl",
    },
  },
  defaultVariants: {
    size: "md",
  },
})

interface BrandLogoProps extends VariantProps<typeof logoSizeVariants> {
  className?: string
}

/**
 * StackUp stacked-cards checkmark mark.
 */
export function BrandLogo({ size = "md", className }: BrandLogoProps) {
  const gradientId = useId()

  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 96 96"
      aria-hidden="true"
      className={cn(logoSizeVariants({ size }), className)}
    >
      <defs>
        <linearGradient id={gradientId} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#db2777" />
          <stop offset="1" stopColor="#9d174d" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="22" fill={`url(#${gradientId})`} />
      <rect x="14" y="60" width="52" height="18" rx="6" fill="#fff" opacity="0.35" />
      <circle cx="23" cy="69" r="2.8" fill="#fff" />
      <rect x="32" y="67.5" width="24" height="3" rx="1.5" fill="#fff" opacity="0.8" />
      <rect x="22" y="39" width="52" height="18" rx="6" fill="#fff" opacity="0.65" />
      <circle cx="31" cy="48" r="2.8" fill="#be185d" />
      <rect x="40" y="46.5" width="24" height="3" rx="1.5" fill="#be185d" opacity="0.6" />
      <rect x="30" y="18" width="52" height="18" rx="6" fill="#fff" />
      <path
        d="M48 27.5 L54 32 L65 22"
        fill="none"
        stroke="#be185d"
        strokeWidth="4.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  )
}

export function BrandWordmark() {
  const { name, accentSuffix } = BRAND
  if (accentSuffix && name.endsWith(accentSuffix) && name.length > accentSuffix.length) {
    const prefix = name.slice(0, name.length - accentSuffix.length)
    return (
      <span className="inline-flex items-baseline">
        <span className="font-normal text-foreground/90">{prefix}</span>
        <span className="inline-block -translate-y-[0.08em] bg-gradient-to-br from-[#db2777] to-[#9d174d] bg-clip-text font-bold text-transparent">
          {accentSuffix}
        </span>
      </span>
    )
  }

  return <>{name}</>
}

interface BrandMarkProps {
  layout?: "horizontal" | "centered"
  size?: VariantProps<typeof logoSizeVariants>["size"]
  showTagline?: boolean
  tagline?: string
  className?: string
}

export function BrandMark({
  layout = "horizontal",
  size = "md",
  showTagline = true,
  tagline,
  className,
}: BrandMarkProps) {
  const resolvedTagline =
    tagline ?? (layout === "centered" ? BRAND.tagline : BRAND.shortTagline)

  if (layout === "centered") {
    return (
      <div className={cn("space-y-3.5 text-center", className)}>
        <div className="flex justify-center">
          <BrandLogo size={size ?? "lg"} />
        </div>
        <div className="space-y-2">
          <h1 className="text-4xl leading-none tracking-[-0.045em]">
            <BrandWordmark />
          </h1>
          {showTagline && (
            <div className="space-y-2">
              <p className="mx-auto max-w-sm text-sm leading-relaxed text-muted-foreground">
                {resolvedTagline}
              </p>
              <div className="flex items-center justify-center gap-2 font-mono text-[10px] font-medium uppercase tracking-[0.16em] text-muted-foreground/80">
                {BRAND.pillars.map((pillar, index) => (
                  <span key={pillar} className="inline-flex items-center gap-2">
                    {index > 0 && (
                      <span
                        aria-hidden="true"
                        className="size-1 rounded-full bg-primary/60"
                      />
                    )}
                    {pillar}
                  </span>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>
    )
  }

  return (
    <div className={cn("flex items-center gap-3", className)}>
      <BrandLogo size={size} />
      <div className="flex flex-col">
        <span className="text-[1.25rem] leading-none tracking-[-0.04em]">
          <BrandWordmark />
        </span>
        {showTagline && (
          <span className="mt-1 font-mono text-[10px] font-medium uppercase tracking-[0.14em] text-muted-foreground">
            {resolvedTagline}
          </span>
        )}
      </div>
    </div>
  )
}
