# Using ADB WiFi

Open **ADB WiFi** from the launcher.

- **Wireless debugging: Off / On** — at the top of the screen. Android may ask you to allow it.
- **Port** — while wireless debugging is on, the box below shows the port in large digits and
  the full `adb connect` command to type on your computer. Only this device's own port is
  shown, not that of another device on the same network.
  - If the port doesn't show up in a few seconds, turn wireless debugging off and on again.
    Android can stop announcing the port after the app was closed. You get a new port.
  - **Refresh** looks for the port and address again.
- **Keep Wi-Fi on during sleep: Off / 2 hours / 4 hours / 8 hours / On** — the black one is
  chosen, and the line below says when it ends. Some devices turn Wi-Fi off a few minutes after
  they go to sleep on battery, and that also turns wireless debugging off.
  - **On** asks the device to leave Wi-Fi running while asleep. This uses a lot of battery: a
    Supernote Nomad lost about 3% an hour asleep with this on, and about 0.1% with Wi-Fi off.
  - **Off** puts back the setting the device had before, and leaves wireless debugging as it is.
  - It stays as you set it, even if you uninstall the app, so switch it off first if you
    are removing the app.
  - Not every device obeys it.
- **2, 4 or 8 hours** keeps Wi-Fi on during sleep for that long, then puts the old setting back
  and turns wireless debugging off.
  - Tap a time to start again from now, or tap **Off** to end it early.
  - If the device is asleep when the time runs out, Wi-Fi turns off as well, to save battery,
    and comes back when you wake the device. Wireless debugging stays off until you turn it on.
    If you had turned Wi-Fi off yourself, it stays off.
  - On a Supernote the timer can end late while the device is asleep, possibly by an hour or
    more, because the Supernote doesn't let apps you install yourself set an alarm that wakes
    it. In one overnight test on a Manta, the 2 hour timer ended 36 minutes late. The longer
    timers haven't been tested overnight. Until the timer ends, Wi-Fi and wireless debugging
    stay on.

- **Schedule** — turns wireless debugging and keeping Wi-Fi on during sleep off at set times,
  and back on afterwards. Tap one to start it, and tap **No schedule** to stop:
  - **Off at night** — 11 pm to 7 am, every day.
  - **Off during work** — 9 am to 5 pm, Monday to Friday.
  - **Off at night and during work** — both of the above.
  - **Only on weekends** — off all day, Monday to Friday.
  - **My own times** — starts as 10 pm to 6 am, every day; change it to what you need.

  While one is running, you can change its times and tap the days it applies to. One time covers
  all the days you pick. A stretch that passes midnight belongs to the day it starts on.
  - Starting a schedule applies it right away: if it isn't an off time now, wireless debugging
    turns on.
  - While a schedule runs, it handles "Keep Wi-Fi on during sleep" too, so that row is hidden.
    Tap **Change Wi-Fi just for now** to bring it back, for example to start a timer.
  - What you change by hand still works, and lasts until the schedule's next change.
  - If an off time starts while the device is asleep, Wi-Fi turns off as well and comes back when
    you wake the device, the same as with the timer.
  - Stopping the schedule leaves wireless debugging as it is, and turns "Keep Wi-Fi on during
    sleep" OFF so it can't empty the battery. If you started a timer, that keeps running.
  - On a Supernote a change can come late while the device is asleep, possibly by an hour or
    more, for the same reason as the timer. If Wi-Fi is off by then, wireless debugging comes
    back when you wake the device.

Wireless debugging still turns off when the device restarts, leaves its Wi-Fi network, or
moves to a different access point. Open the app and turn it on again.
