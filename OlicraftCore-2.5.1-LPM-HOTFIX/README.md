# OlicraftCore 2.5.1

Plugin source for Purpur/Paper 1.21.11, Java 21. Build with `mvn clean package`; GitHub Actions workflow is in `.github/workflows/build.yml`. The output is a shaded JAR with SQLite JDBC.

## OliCoin
- `/bal`, `/pay <nick> <amount>`, `/baltop` and `/top`.
- `/oc cheque <amount>` creates a paper cheque; `/oc coin <amount>` creates a physical gold-nugget token.
- Cheques and coins use unique persistent SQLite token IDs. A token can be redeemed only once, even if its item is copied.
- `/shop`, `/shop buy <MATERIAL> [amount]`, `/shop sell <MATERIAL> [amount]`; prices are configurable in `config.yml`.
- `/ah`, `/ah sell <price>`, `/ah buy <ID>`, `/ah cancel <ID>`; listings persist in SQLite, expire from public listings after the configured duration, and purchases debit/credit balances transactionally.

The shop and auction house currently use commands, not inventory GUIs. Expired auction listings are hidden; the seller can retrieve an expired listing with `/ah cancel <ID>`.

## Dungeons
- Tiers: F, E, B, A, S, S+.
- Two natural Nether entrance markers spawn every 10 minutes while at least one player is online; each remains for 60 minutes. Portal placement requires an open 10-block vertical column, keeps the full fixed dungeon footprint inside the world border and spaces active portals apart. Right-click the marker to start the matching tier; a failed start no longer consumes the portal.
- `/dungeon coordinats` lists active entrance coordinates. Admin test command: `/dungeon build <tier>`; playable admin command: `/dungeon run <tier>`.
- A run has two compact mob chambers and a final boss chamber. Clearing each mob chamber unlocks its reward chest and opens the iron-bar gate to the next stage. Mob spawn points are separated from the room chests, and the structure clearing bounds now cover the full entrance and boss-room footprint. Defeating the tier boss unlocks the two copper boss chests.
- Boss roster: F Husk (30 HP/3 damage), E Stray (45/4), B Cave Spider (60/5), A Vindicator (85/6), S Hoglin (110/7), S+ Ravager (140/8). S+ receives a more elaborate Netherite/gilded-blackstone visual treatment.
- Chest loot and OliCoin rewards scale by tier. Legendary weapon drops are integrated into the S/S+ boss chests. The S and S+ chances are configurable in `dungeons.special-weapons`.

## Other systems
Homes, TPA and RTP modules are included. Their runtime behavior still needs in-game testing.

## Build and test status
This archive is source code, not a ready-to-install JAR. Source archive integrity and basic project metadata can be checked here, but Maven compilation and live-server testing have not been performed in this environment. Build through GitHub Actions or `mvn clean package`, then test on a staging Purpur 1.21.11 server before replacing a live plugin. The S/S+ special-weapon drop logic is present in the source. It still requires live-server testing.


## Moduł broni żywiołów – początek

Dodano identyfikowane przez PDC przedmioty Inferno, Tidal, Windmace i Terra oraz komendę administratora `/weapon give <gracz> <inferno|tidal|windmace|terra>`. Broń może być nagrodą z bossów lochów S/S+: w S każda z dwóch skrzyń wykonuje osobny rzut, a w S+ jest jeden wspólny rzut na cały pokój bossa. Domyślne szanse 1% i 5% pozostają wartościami konfiguracyjnymi/prowizorycznymi.

Późniejsze wersje rozwinęły ten moduł o umiejętności PPM/LPM i integrację dropu z nagrodami bossów.

## Bronie żywiołów (2.0.0)

- **Inferno**: LPM – laser podpalający cel (Fire Aspect VII); PPM – ładowany Fireball (5 s, 12 obrażeń przed redukcją pancerza).
- **Tidal**: LPM – Riptide bez wymogu wody/deszczu i bez obrażeń; PPM – fala po 3 s, zadaje 6 obrażeń i odrzuca trafionych.
- **Windmace**: LPM – zwykły atak Mace z Wind Burst II i Density VII; PPM – mocny wyrzut gracza w górę.
- **Terra**: LPM – pułapka na 5 s, 1 serce obrażeń na sekundę; PPM – doskok i trzy kopce za graczem, które łapią przeciwników.

Uwaga techniczna: standardowe zdarzenia Bukkit/Paper nie przekazują momentu puszczenia PPM dla dowolnego przedmiotu. W tej wersji Fireball i fala uruchamiają się po pełnym czasie kanałowania, jeśli gracz nie zmieni slotu, nie dostanie obrażeń i nie przerwie akcji zmianą ręki/wyjściem. Dokładne anulowanie w chwili puszczenia PPM wymaga odczytu pakietów (np. ProtocolLib).


### Inferno – ładowanie Fireballa (2.1.0)
- Jedno kliknięcie PPM rozpoczyna 5-sekundowe ładowanie widoczne na pasku bossa.
- Gracz może obracać kamerą, ale każda zmiana pozycji, skok, odrzut, obrażenia lub zmiana przedmiotu przerywa ładowanie.
- Po pełnym naładowaniu Fireball wystrzeliwuje automatycznie. Nie jest wymagany żaden mod ani klient po stronie gracza.


## Inferno – ładowanie Fireballa (2.2.0)

- PPM rozpoczyna ładowanie przez 5 sekund (domyślnie).
- Pasek postępu jest widoczny jako BossBar; kamera może się obracać.
- Zmiana pozycji, otrzymanie obrażeń, zmiana slotu, wyrzucenie przedmiotu lub wyjście z serwera anuluje ładowanie.
- Po ukończeniu ładowania wystrzeliwany jest SmallFireball; obrażenia domyślnie 12 HP (6 serc) i podlegają redukcji pancerza.
- LPM emituje laser w zasięgu 12 bloków i podpala trafiony cel na 28 sekund (ustawienia odpowiadają efektowi Fire Aspect VII).
- Parametry można zmieniać w sekcji `weapons.inferno` w config.yml.
- Nie jest wymagany żaden mod ani klient po stronie gracza.

**Status:** źródła ZIP; kompilacja i test serwerowy nie zostały potwierdzone w tym środowisku.


## OlicraftCore 2.3.0 – Tidal
- PPM: ładowanie Water Wave przez 3 sekundy z niebieskim paskiem; ruch, obrażenia, zmiana slotu lub zmiana ręki przerywają ładowanie.
- Water Wave przesuwa się do przodu, zadaje konfigurowalne obrażenia (domyślnie 6 HP = 3 serca) i odrzuca trafione cele. Obrażenia podlegają redukcji pancerza. Fala zatrzymuje się na pełnym bloku.
- LPM: Riptide wyrzuca gracza w kierunku patrzenia, działa bez wody i deszczu, nie zadaje obrażeń. Obsługuje także zamach przy ataku w encję.
- Parametry Tidal znajdują się w sekcji `weapons.tidal` w config.yml.


## OlicraftCore 2.5.0 – Terra i drop broni specjalnych

### Terra 🌍
- LPM: Earth Trap – unieruchamia cel na 5 sekund i zadaje 2 HP (1 serce) co sekundę; obrażenia typu MAGIC omijają zwykłą redukcję pancerza.
- PPM: Earth Dash – szarża do przodu i dokładnie trzy kopce deepslate za graczem; trafione istoty zostają złapane przez Earth Trap.
- Cooldowny i parametry umiejętności są konfigurowalne w `weapons.terra`.

### Drop broni w lochach
- Loch S: każda z dwóch skrzyń bossa wykonuje niezależny rzut 1%; maksymalnie jedna broń w każdej skrzyni.
- Loch S+: jeden wspólny rzut 5% dla obu skrzyń; maksymalnie jedna broń w całym pokoju bossa.
- Wylosowana broń jest jedną z czterech: Inferno, Tidal, Windmace lub Terra.
- Poziomy F, E, B i A nie losują broni specjalnych.
- Szanse można zmieniać w `dungeons.special-weapons`.

Weryfikacja wydania: archiwum ZIP i składnia YAML sprawdzone. To paczka źródeł; kompilacja Maven i test na serwerze Purpur nie zostały wykonane w tym środowisku.


## OlicraftCore 2.5.1 – poprawka obsługi LPM

- Poprawiono aktywację LPM dla Inferno, Tidal i Terra podczas zamachu w encję. Sam `PlayerInteractEvent` nie obejmuje niezawodnie ataku w moba/gracza, dlatego umiejętności obsługuje teraz także `PlayerAnimationEvent`.
- Cooldowny zapobiegają podwójnemu uruchomieniu, jeśli serwer wyśle oba zdarzenia.
- Windmace nadal używa zwykłego ataku maczugą; nie uruchamia dodatkowej umiejętności LPM.

## Weryfikacja 2.5.1

- ZIP: kontrola integralności.
- `config.yml` i `plugin.yml`: parsowanie YAML oraz kontrola wymaganych ustawień.
- Kod: kontrola obecności handlera animacji LPM i reguł dropu S/S+.
- Maven/Paper API oraz działanie na żywym Purpurze: niezweryfikowane w tym środowisku (brak Maven i serwera testowego). Paczka zawiera źródła, nie gotowy JAR.
