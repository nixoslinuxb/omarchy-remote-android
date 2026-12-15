## Clipboard shares need your OK

When another phone shares its clipboard with this one, the text no longer
replaces your clipboard silently. A card names the sender and shows the text;
nothing is written until you tap accept (the close button declines it). The
card is icon-only like the rest of the app.

Clipboard and file sharing between phones is also bounded on the computer side:
up to 1 GiB per relayed file and 2 GiB / 200 files queued for a phone that is
offline, so one phone cannot fill the computer's disk or make the recipient's
sync expensive. The `Send clipboard` notice says the share is waiting for
approval when it goes to another phone.

### Install

```bash
adb install -r org.omarchyremote-1.1.6.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.9 (clipboard offers and relay quotas).
