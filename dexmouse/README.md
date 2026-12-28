# DeX Mouse (prototype)

Standalone Android app that turns a physical gamepad into a system mouse on
Android/DeX. It uses Shizuku to run a shell-UID helper, AOSP `getevent` to
read a selected physical controller event node, and AOSP `uinput` to create
a real virtual mouse device. It does not draw a cursor in an app overlay.

## Current prototype controls

- Left stick: relative mouse movement
- A: left click
- B: right click
- L3: toggle mouse mode on/off
- LT/RT: one scroll step per trigger event (tuning remains)
- App buttons: connect Shizuku, create the virtual mouse, start/stop the controller reader

## Device setup

1. Start Shizuku and grant DeX Mouse permission.
2. Find the Xbox controller event node with `adb shell getevent -lp`.
   Locate the device block whose name identifies the Xbox controller, then
   note its `/dev/input/eventN` path.
3. Enter that path in the app (for example `/dev/input/event7`).
4. Connect Shizuku, create the virtual mouse, then start the controller reader.
5. Switch to the DeX display and test the left stick. L3 toggles mouse mode.

## Important prototype limitations

- Event-node auto-discovery is not implemented yet; choose the Xbox node,
  not the touchscreen, keyboard, or another input device.
- The event labels emitted by `getevent -lt` vary by controller/firmware.
  If the stick or buttons do not respond, collect
  `adb shell getevent -lt /dev/input/eventN` output while moving/pressing
  controls so the parser can be adapted to the S24's actual event format.
- The current activity owns the Shizuku connection. A persistent foreground
  service, automatic device detection, user-adjustable sensitivity, and
  configurable button mapping are planned before calling this a stable build.
- This is an experimental debug APK. It has not yet been validated on the
  target phone or DeX display.
