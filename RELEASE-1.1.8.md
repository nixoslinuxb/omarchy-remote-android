## Mirror like a desktop remote

The mirror window now takes input closer to scrcpy and stays fresher:

- **Richer input**: right click is Back, middle click is Home; holding the
  pointer still sends a long-press; two quick clicks register as a double tap.
  The keyboard sends arrow keys, Home/End, Page Up/Down, Tab, forward Delete,
  Shift-extended selections and Ctrl+C/X/V/A (copy, cut, paste, select all) to
  the focused field; outside a text field the arrows scroll the page.
- **Screen off**: the new **Screen off** button in the mirror window (or
  Ctrl+O) turns the phone's display panel off while mirroring keeps running,
  the same idea as scrcpy's turn-screen-off. The display is always restored
  when the mirror ends.
- **Clipboard sync**: while a mirror is open, text copied on the phone reaches
  the computer clipboard and text copied on the computer is available on the
  phone. Clips flagged sensitive (passwords, one-time codes) are skipped.
- **Lower latency**: smaller upload batches, no B-frames / realtime encoder
  priority where supported, TCP_NODELAY, a much shorter server queue, packet
  flushing from the decoder, and drawing on the compositor's frame clock.

### Install

```bash
adb install -r org.omarchyremote-1.1.8.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.13.
