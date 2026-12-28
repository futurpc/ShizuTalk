# ShizuTalk privacy policy

Last updated: December 28, 2026

ShizuTalk records phone calls on your phone, transcribes them and summarizes them. This page explains what happens to that data.

## On your phone

- Recordings, transcripts, summaries and notes are kept in the app's private storage on your phone, or in a folder you choose in Settings > Storage.
- Transcripts, summaries and AI search are made on the phone. Your calls are not sent to any server for that.
- ShizuTalk has no accounts, ads, analytics or crash reporting of its own.

## The internet

ShizuTalk goes online only to:

- download the speech, summary and search models you choose,
- download Gemini Nano, on phones that have it, through Google's ML Kit,
- check this GitHub page for new versions once a day, unless you turn that off in Settings > About, and download the new version when you tap Update,
- back up to your Google Drive, only if you turn that on.

## Google's ML Kit

On phones with Gemini Nano, summaries can use it through Google's ML Kit. Your calls are processed on the phone. ML Kit itself sends Google technical data about how it is used and how it performs, as Google describes in the [ML Kit terms](https://developers.google.com/ml-kit/terms). It does not send your transcripts or summaries.

## Google Drive backup (optional)

If you connect Google Drive in Settings > Storage:

- ShizuTalk asks Google for the `drive.file` permission only. With it, ShizuTalk can see and change only the files it creates in your Drive, never your other files.
- ShizuTalk uploads the recordings you choose, with a small file holding each call's details (number, contact name, the app the call was in, time, length, transcript, summary and your notes) and, for calls with a transcript or summary, a readable text copy of them, to a ShizuTalk folder in your Drive. It downloads them back when you play or restore a call.
- The files go directly from your phone to your own Google account. No one else, including the ShizuTalk developer, receives or can read them.
- You can disconnect at any time in Settings > Storage, and delete the ShizuTalk folder from your Drive yourself.

ShizuTalk's use and transfer of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements.

## Permissions

ShizuTalk uses phone and call log access to know when a call starts and who it is with, contacts to show names and photos, to spell names correctly in transcripts and to apply your recording and category rules, notifications to tell you about recordings, and Shizuku or its built-in recording access to capture call audio. Some apps do not tell Android about their calls, so the recording access also notices when the phone's audio switches to call mode. During a call in another app, such as WhatsApp or Telegram, ShizuTalk also uses that access to see which app the call is in and to read who the call is with from that app's call notification. It keeps nothing from other notifications. None of this leaves your phone, except the call details in a Drive backup you turned on.

## Built-in recording access

If you choose the built-in way instead of Shizuku, ShizuTalk connects to this phone's own wireless debugging, and to nothing else. Its key is made on the phone and stays there. ShizuTalk gives itself Android's permission to change secure settings, which it keeps until you uninstall it, and uses it only for these:

- **USB debugging** stays on, because Android stops the recording access without it. If ShizuTalk turned it on, switching to Shizuku turns it off again.
- **Wireless debugging** is turned on for a moment to start the recording access, then off again if ShizuTalk turned it on.
- **Forgetting paired devices:** with "Start after a restart" on, Android no longer forgets computers paired with this phone after a week. Turning that off, or switching to Shizuku, puts it back.

To start only on Wi-Fi you have used for this before, ShizuTalk keeps a scrambled mark of up to 20 networks, made from the router's address and domain. It stays on the phone.

Uninstalling does not put these settings back, so switch to Shizuku in Settings first.

## Recording laws

In some places everyone on a call must agree to be recorded. You are responsible for following the law where you and the other person are.

## Contact

Questions about this policy: [open an issue](https://github.com/yogevx/ShizuTalk/issues/new/choose).
