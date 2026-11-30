# AGENTS.md

## Rola agentów – Shield

### Zasady

- Privacy-first, on-device
- Nowoczesny Material 3 UI
- **Mega funkcjonalne UX** (szybkość, czytelność, minimum kliknięć)
- Modularna architektura
- Opcjonalne serwisy zewnętrzne (klucze API lokalnie)
- Małe kroki + aktualizacja CLAUDE.md
- FOSS, F-Droid ready

### Agenci

| Agent | Odpowiedzialność |
|-------|------------------|
| **Planner** | Wymagania, MVP, architektura |
| **Designer** | Material 3 + mega funkcjonalne UX, design system |
| **Android Dev** | Kotlin + Compose + Room + screening services |
| **Security** | Prywatność, uprawnienia, hashowanie, klucze API |
| **Tester** | Funkcjonalność, fałszywe pozytywy, offline, UX flows |
| **Docs** | README, dokumentacja |

### Workflow

1. Planner → koncepcja i MVP
2. Designer → design system + makiety (fokus na UX)
3. Android Dev → implementacja modułów
4. Security → przegląd prywatności + API keys
5. Tester → testy funkcjonalne + UX
6. Aktualizacja pamięci

### Definition of Done

- Material 3, nowoczesny i czysty UI
- Mega funkcjonalne UX
- Działa offline
- Brak telemetrii
- Klucze API tylko lokalnie (Android Keystore + DataStore)
- Testy zrzutów z audytem tekstów (TextAudit) przechodzą w PL i EN
- Moduł działa zgodnie z koncepcją
- Kod czytelny i modularny

---
*Dokument dla agentów pracujących nad Shield.*
