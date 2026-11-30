# Location & Local Intelligence Setup

Suzy AI includes a user-controlled, foreground-only Location module (`LocationHelper.kt` + `LocationScreen.kt`).

## Features
- On-demand current location via Android `LocationManager` (no mandatory Play Services dependency).
- Displays latitude, longitude, accuracy (±meters), provider, timestamp, and reverse-geocoded address via `Geocoder`.
- 1-tap Nearby Places shortcuts (*Hospitals, Pharmacies, Petrol Pumps, Restaurants, ATMs, Transit*) that open safely in Maps.

## Privacy & Android OS Limits
- Foreground-only on explicit user tap. No background tracking and no location history stored by default.
- Supports both Approximate (`ACCESS_COARSE_LOCATION`) and Precise (`ACCESS_FINE_LOCATION`) permissions with graceful fallback when GPS is off or permission is denied.
