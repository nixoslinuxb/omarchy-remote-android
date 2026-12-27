## Workspaces tabs without arrows, icon-only Apps grid

- **Workspaces**: the previous/next arrow buttons under the numbered tabs are
  gone; tap a workspace number to switch, hold an open app and drop it on a
  number to move the window there.
- **Apps**: the page is now an icon-only grid — every application shows its
  own icon in a rounded glass tile, with the search field on top (magnifier
  icon); tap a tile to open the app on the computer.
- Every icon loads through one page-level cache in both pages (icons no
  longer disappear when the list re-renders).

### Install

```bash
adb install -r org.omarchyremote-1.1.32.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.44 or newer.
