## Folders, find-my-phone and direct phone-to-phone

- **Folder sending**: the new folder button picks a folder with the system
  picker; add as many folders as you like to one batch, then send. The folder
  tree is preserved on the computer (`~/Documents/omarchy-remote/<folder>/...`)
  and on another phone (`Downloads/OmarchyRemote/<folder>/...`). Files the
  computer sends from a folder arrive with the same structure.
- **Direct phone-to-phone (P2P)**: when another online phone has its listener
  up, its row in the send sheet shows a bolt. Tapping the bolt sends the
  clipboard, files or folders straight to that phone over its own pinned TLS
  listener; the computer only introduces the two phones (address, certificate
  fingerprint, short-lived token) and never carries the bytes. If the direct
  path fails the share falls back to the computer relay automatically.
- **Find phone and battery**: the phone reports its battery level (shown in the
  computer's bar) and rings and vibrates for up to a minute when the computer
  asks, with a Stop action in the notification.
- **Longer folder paths in Downloads**: received files from the relay keep
  their relative folders too.

### Install

```bash
adb install -r org.omarchyremote-1.1.7.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.12 (folder paths, direct P2P coordination, battery and ring).
