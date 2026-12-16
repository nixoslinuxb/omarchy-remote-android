## Game second screen

When a fullscreen game starts on the computer, the phone turns into a second
screen by itself:

- **FPS** of the running game in a large glass card (via MangoHud on the
  computer; shows a hint if MangoHud is not installed).
- **CPU, GPU, RAM and disk** cards with usage bars, percentages and
  temperatures, using new liquid-glass surfaces and original SVG icons
  (chip, graphics card, memory, drive, gauge, thermometer).
- **Volume** as a glass slider with volume-down / volume-up buttons; holding
  either button mutes, and the panel says "Muted" while muted.
- A close button returns to the normal remote page; a "Game running" banner
  there opens the second screen again. When the game ends the phone returns to
  the remote page automatically.

### Install

```bash
adb install -r org.omarchyremote-1.1.12.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.19. FPS needs `mangohud` (and `lib32-mangohud` for 32-bit
games) installed on the computer.
