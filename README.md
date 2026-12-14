# FootballGM

An offline, single-player soccer GM game for mobile. You run a club from division 9 of a fictional ten-division pyramid and try to reach the Premier Division. Free to play for the first season, with a one-time Full game unlock after that (see [docs/PLAY_STORE.md](docs/PLAY_STORE.md)). See [docs/DESIGN.md](docs/DESIGN.md) for the design.

## Run it

```bash
npm install
npm run dev          # open http://localhost:5173 (use your browser's phone view)
npm test             # unit tests
npm run sim -- 10    # headless balance run: 10 seasons, prints goals/game, home/draw/away, OVR drift
npm run build        # web version in dist/ (GitHub Pages)
npm run build:play   # Google Play edition in dist-play/ (bundled into the Android app)
npm run build:single # one self-contained HTML file in dist-single/ (easy to share or open on a phone)
```

### Android app (Capacitor)

The Google Play app is a Capacitor project in `android/` (Node 24+, JDK 21, Android Studio). It bundles the Play edition.

```bash
npm run cap:sync      # build:play + copy into android/
npx cap open android  # open in Android Studio, run on a phone or emulator
```

Signed Play bundles come from GitHub Actions (Android app bundle > Run workflow); see docs/PLAY_STORE.md.

## Layout

| Path | What |
|---|---|
| `src/core/` | Pure game logic, no UI: world builder, match engine, season loop, systems. Seeded RNG, runs headless in Node. |
| `src/core/data/pyramid.ts` | ~1,080 fictional clubs in a ten-division pyramid by league, with grounds and capacities. |
| `src/storage/` | SQLite save (sql.js), persisted to IndexedDB; only changed rows are rewritten each week. |
| `src/ui/` | Preact UI: hub, squad, transfers, club, league tabs. |
| `scripts/` | Headless sim runner and e2e checks. |
| `android/` | Capacitor Android app for Google Play, with the native Play Billing plugin. |
| `twa/` | Old Trusted Web Activity config (fallback), the purchase acknowledgement worker and the assetlinks site. |
| `store/` | Google Play listing text and graphics. |

## Data

Every club, stadium, league and player is fictional and generated; no real club names, crests or player ratings ship with the game. Clubs abroad (Spanish, German, Italian, French, Portuguese, Dutch and Scottish leagues) exist as squads in the transfer database only; no fixtures are played for them.
