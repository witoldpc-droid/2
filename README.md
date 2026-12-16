# OBSIDIANFARM 1.0.1 — Fabric 1.21.4

## Poprawki względem 1.0.0

- Kopanie rozpoczyna się przez `ClientPlayerInteractionManager.attackBlock(pos, side)`. `updateBlockBreakingProgress(pos, side)` jest używane do kontynuowania kopania w kolejnych tickach.
- Aktywne kopanie jest anulowane przy zmianie celu, utracie widoczności, otwarciu ekranu GUI i zatrzymaniu automatu.
- Automat nie wybiera obsydianu bezpośrednio przylegającego do aktywnych bloków portalu Netheru (ochrona ramy aktywnego portalu).
- Wejście do portalu jest wykrywane przez sprawdzenie przecięcia portalu z obszarem kolizji gracza.
- Ujednolicono identyfikator moda, klasę startową, pakiet i nazwę artefaktu.
- Workflow kończy się błędem, jeśli plik JAR nie zostanie wygenerowany.

## Uruchomienie

1. Użyj wyłącznie na serwerze, na którym automatyzacja jest dozwolona.
2. Stań w Overworldzie przed portalem i patrz w kierunku, w którym postać ma wejść.
3. Upewnij się, że komenda `/home` wraca do tej lokalizacji i otwiera menu zawierające przycisk w postaci zielonego lub limonkowego łóżka.
4. Umieść diamentowy albo netherytowy kilof na hotbarze i zostaw wolne miejsce w ekwipunku.
5. Naciśnij `O`, aby włączyć albo wyłączyć pętlę.

## Co robi

Mod klientowy wchodzi do portalu, po załadowaniu Netheru szuka widocznych bloków obsydianu w niewielkim obszarze wokół gracza, wybiera najbliższy blok w zasięgu, rozpoczyna i kontynuuje kopanie, a gdy nie znajduje kolejnego celu, wysyła `/home` i klika rozpoznany zielony/limonkowy przycisk łóżka w menu. Po powrocie do Overworldu cykl jest powtarzany.

## Ograniczenia

- To nie jest generator obsydianu ani autonomiczny eksplorator Netheru. Mod kopie tylko widoczny obsydian w lokalnym obszarze wyszukiwania (około 11 × 9 × 11 bloków).
- Ochrona ramy działa, gdy portal jest aktywny i jego bloki portalu są widoczne w świecie klienta. Nie traktuj jej jako pełnej ochrony każdej nieaktywnej lub uszkodzonej konstrukcji.
- Mod zakłada konkretną konfigurację `/home`. Jeśli serwer używa innego menu lub innego koloru przycisku, automatyczny powrót nie zadziała.
- Zachowanie zależy od serwera, opóźnień i zasad anty-cheat. Nie można potwierdzić pełnego działania bez testu w grze na docelowym serwerze.

## Budowanie

Wymagania: JDK 21, Gradle 8.12. Projekt zawiera workflow GitHub Actions w `.github/workflows/build.yml`. Każdy push uruchamia `gradle --no-daemon clean build`; po udanej kompilacji artefakt `obsidianfarm-1.0.1` zawiera `obsidianfarm-1.0.1.jar`.
