# Using ADB WiFi

Open **ADB WiFi** from the launcher.

- **Turn ON** — switches wireless debugging on. Android may ask you to allow it. The screen
  then lists the `adb connect` address to use from your computer.
- **Turn OFF** — switches wireless debugging off.
- **Refresh** — re-reads the current state and address.
- **Keep Wi-Fi on during sleep: ON / OFF** — tap to switch. Some devices turn Wi-Fi off a few
  minutes after they go to sleep on battery, and that also turns wireless debugging off.
  - **ON** asks the device to leave Wi-Fi running while asleep. This uses more battery.
  - **OFF** puts back the setting the device had before.
  - It stays as you set it, even if you uninstall the app, so switch it OFF first if you
    are removing the app.
  - Not every device obeys it.
- **2 hours / 4 hours / 8 hours** — keeps Wi-Fi on during sleep for that long, then puts the
  old setting back and turns wireless debugging off. The button above shows the end time.
  - Tap a different time to start again from now, or tap the button above to end it early
    (that leaves wireless debugging as it is).
  - If the device is asleep when the time runs out, Wi-Fi itself may stay on until the next
    time it wakes and goes back to sleep.
  - On a Supernote the timer can end late while the device is asleep, possibly by an hour or
    more, because the Supernote doesn't let apps you install yourself set an alarm that wakes
    it. In one overnight test on a Manta, the 2 hour timer ended 36 minutes late. The longer
    timers haven't been tested overnight. Until the timer ends, Wi-Fi and wireless debugging
    stay on.

Wireless debugging still turns off when the device restarts, leaves its Wi-Fi network, or
moves to a different access point. Open the app and tap **Turn ON** again.
