# CNC Çizim for Android

An independent Android sketching app for preparing simple 2D CNC router
drawings. It exports millimetre-based DXF files that can be opened in a
desktop CAD/CAM program.

## Current prototype

- Draw lines, rectangles and circles with touch or a stylus.
- Coordinates are rounded to the nearest millimetre.
- Enter tool diameter, cut side, depth, step-down, feed, spindle speed and safe Z per shape.
- Select each shape and export a basic contour G-code file.
- Undo the last shape or clear the drawing.
- Export DXF or general 3-axis G-code through Android's document picker.

This prototype does not connect to or control a CNC machine. Its G-code is a
basic generic 3-axis output, not tuned to a specific controller. A single
G-code file supports one tool diameter. Simulate it and check clearances,
offsets, feeds, spindle settings and controller compatibility before machining.

## Build

With Android SDK 36 and a Java 17+ JDK installed, run this from the repository
root:

```sh
./android/gradlew -p cnc-draw-android :app:assembleDebug
```
