# VirtualLocation 0.4.0

## Route planning and test playback
- Tap the map once to select a coordinate.
- Long-press the map to append a route waypoint.
- Use **Add route point** to append the currently selected coordinate.
- Adjust the route speed slider (1.0–20.0 m/s), then start or stop playback.
- Save a route locally, or import/export a GPX track, route, or waypoint file.
- Clear route removes the in-memory route and its locally saved copy.

## Coordinate and platform notes
- Coordinates are displayed and entered as WGS-84 latitude/longitude.
- The map uses OpenStreetMap tiles; tile availability depends on network access and the tile provider's usage policy.
- Android's documented test-provider API intentionally identifies these positions as mock/test locations. This app is for testing apps and services you own or are authorized to test; it does not conceal mock-location status or bypass another app's integrity checks.

## Build and verification
- CI builds a debug APK with Android SDK 36 and Java 17.
- A successful CI build confirms compilation and packaging only. It does not replace testing on a physical device.
