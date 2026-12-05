/**
 * @file site.ts
 * @description Central configuration file for the website's metadata, links, and constant values.
 * @module lib/site
 */

/**
 * Global site configuration object.
 * Contains metadata, external links, and author information used throughout the application.
 */
export const siteConfig = {
  name: "TPlayer",
  version: "v1.8.4",
  description:
    "Advanced mpv-based video player for Android with powerful features, seamless playback, and open-source freedom.",
  url: "https://github.com/viceren/TPlayer",
  ogImage:
    "https://raw.githubusercontent.com/viceren/TPlayer/main/website/public/featureGraphic.png",
  icons: {
    icon: "/icon.svg",
    apple: "/apple-icon.png",
  },
  links: {
    github: "https://github.com/viceren/TPlayer",
    releases: "https://github.com/viceren/TPlayer/releases",
    latestRelease: "https://github.com/viceren/TPlayer/releases/latest",
    contributors: "https://github.com/viceren/TPlayer/graphs/contributors",
  },
  author: {
    name: "viceren",
    url: "https://github.com/viceren",
  },
} as const;

export type SiteConfig = typeof siteConfig;
