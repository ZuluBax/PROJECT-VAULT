# ADR 0010: CameraX Compose viewfinder (`camera-compose`) instead of `camera-view`
Date: 2026-12-10. Status: Accepted.

**Context:** `androidx.camera:camera-view` 1.7.0 depends on `camera-video`, which pulls in `androidx.media3` and
adds the `ACCESS_NETWORK_STATE` permission. The manifest security gate caught this on the first build.
**Decision:** use `camera-compose` (`CameraXViewfinder`) + `camera-camera2` + `camera-lifecycle`. No video module,
no AppCompat/Fragment, and Compose-native.
**Consequences:** no extra permissions; a smaller APK. We bind the Preview and ImageAnalysis use cases ourselves (QrScannerScreen.kt).
