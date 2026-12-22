# Google Drive sign-in: error 8, UNREGISTERED_ON_API_CONSOLE

Connecting Google Drive in Settings can fail with "8: [8] Unknown error [status=UNREGISTERED_ON_API_CONSOLE]".
It means Google does not know this build of the app. It cannot be fixed in the app code: the app has to be
registered in a Google Cloud project once.

1. Open Google Cloud Console and pick (or create) a project. Under APIs and services, Library, turn on the
   **Google Drive API**.
2. Under APIs and services, OAuth consent screen: set it up as External, and in **Test users** add the Google
   account used on the phone. (While the app is in "Testing", only test users can sign in.)
3. Under Credentials, Create credentials, **OAuth client ID**, type **Android**:
   - Package name: `app.focusproject`
   - SHA-1 certificate fingerprint: `91:0E:18:C1:F3:0D:66:AE:B0:D4:BF:0E:AA:D1:8B:D8:F7:CC:D7:1C`
     (the fixed key in `app/signing/focusproject.jks`, which every release APK is signed with).
4. Wait a few minutes, then tap Connect Google Drive again. No client ID goes into the app.

The only permission asked is `drive.file`: the app sees just the files it creates ("Focus backups").
Error 10 (DEVELOPER_ERROR) has the same cause: a package name or SHA-1 that does not match.
