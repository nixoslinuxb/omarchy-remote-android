## Copy files from the computer into the phone

- The computer's mounted phone folder and Phone Files window can now copy files
  and whole folders **into** the phone folder being viewed (paste/drop in
  Folio, `cp`, or the window's copy buttons), and create, rename or delete
  items there. Android writes to a hidden temporary file and moves it into
  place, keeps path checks and refuses its reserved folders.
- Only the paired computer can use the file routes; phone-to-phone sharing
  keeps to its clipboard and Downloads delivery paths.

### Install

```bash
adb install -r org.omarchyremote-1.1.16.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.30.
