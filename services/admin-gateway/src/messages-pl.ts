// All user-facing text of the gateway's own pages. Everything else is rendered by admin-api.

export interface GatewayMessage {
  title: string;
  body: string;
}

export const messages = {
  site: {
    name: "Panel administratora",
    requestIdLabel: "Identyfikator żądania",
  },
  stopped: {
    title: "Panel administratora jest wyłączony",
    body: "Panel administratora jest wyłączony, żeby oszczędzać budżet. Uruchom instancję workflow, poczekaj około dwóch minut i odśwież stronę.",
    startLink: "Uruchom panel (GitHub Actions)",
  },
  misconfigured: {
    title: "Panel administratora jest niedostępny",
    body: "Brama panelu nie ma kompletnej konfiguracji. Zgłoś to opiekunowi wdrożenia i podaj identyfikator żądania.",
  },
  rateLimited: {
    title: "Za dużo prób logowania",
    body: "Z tego adresu było zbyt wiele prób logowania. Spróbuj ponownie za minutę.",
  },
  forbidden: {
    title: "Brak dostępu",
    body: "Żądanie nie przeszło weryfikacji Cloudflare Access. Zaloguj się ponownie przez Access.",
  },
  internal: {
    title: "Błąd bramy",
    body: "Wystąpił nieoczekiwany błąd. Spróbuj ponownie i podaj identyfikator żądania, jeśli problem wróci.",
  },
} as const satisfies Record<string, Record<string, string>>;
