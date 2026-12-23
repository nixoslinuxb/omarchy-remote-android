## Browse phone files from the computer

- New **Share phone files** card: allow the paired computer to browse this
  phone's storage (Android "all files access"). The computer's Phone Files
  window lists folders and files and copies single files, whole folders or a
  selection to `~/Downloads/Phone Files/<phone>/`, keeping the folder path.
- Read-only, only over the paired connection; a notification prompts when the
  computer asks before access is granted.

### Install

```bash
adb install -r org.omarchyremote-1.1.15.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.28.
