# Architecture

A standalone Wear OS app: the watch finds its own location and talks to MTA directly, with no
phone app. Everything is in `app/src/main/java/com/dngro/transit/`.

## Data flow

```
GPS ─► BusViewModel.refresh()
         │
         ├─ BusRepository.getNearbyStops()      MTA OneBusAway: stops near you (cached per spot)
         ├─ BusRepository.getStopMonitoring()   MTA SIRI: live buses, crowding, alerts
         ├─ ScheduleCache.get()                 MTA OneBusAway: today's timetable (once a day)
         │
         └─ buildRoutes()  ─►  UiState.Success  ─►  BusApp (Compose screens)
```

The tile, widget, watch-face complication and bus tracking reuse the same pieces, but start from
your starred buses instead of your location (a star remembers its stop).

## Packages

| Package | What's in it |
|---|---|
| `data/` | Talking to MTA and storing things. `BusRepository` (network + error handling), `MtaApiService` (endpoints), `MtaModels` (JSON shapes), `Schedule`/`ScheduleCache` (timetables), `Alerts` (service alerts), `AppPrefs` (settings, stars, saved results), `SavedPlaces` (stops near places you use the app) |
| `presentation/` | The app. `BusViewModel` (state + actions), `BusMapping` (turns MTA data into route cards: nearest stop wins, live + scheduled merged), `Commute` (walking time, "too soon", Next bus), `Crowding`, `FavoriteEtas` (starred buses for tile/widget), and the screens: `MainActivity`, `BusApp`, `BusList`, `StopScreen`, `SetupScreens`, `AmbientScreen` |
| `alerts/` | Bus tracking as a Wear OS 7 Live Update: `Tracking` (pure rules), `ArrivalAlerts` (notification, refresh alarm, buzz) |
| `tile/` | The tile (cards for starred buses) |
| `widget/` | The Wear OS 7 widget (Glance Wear, alpha) |
| `complication/` | Watch-face slot: next starred bus as a live countdown |

## Rules of thumb
- **Pure logic is unit-tested** (`app/src/test`). Files like `BusMapping.kt`, `Commute.kt`,
  `Tracking.kt`, `Schedule.kt` have no Android types on purpose.
- **MTA data is messy.** Fields can be a string or a one-element array, missing, or shaped
  differently than documented. Parsers return "nothing" rather than throw.
- **Times are stored as instants and turned into "N min" when drawn**, so labels never go stale.
- **Battery:** refresh only while the screen is on, cache what doesn't change (stops, timetables),
  and let the system count down (tile timeline, complication, Live Update chip) instead of waking up.
