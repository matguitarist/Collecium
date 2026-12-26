# Turning on Google Drive

Sync with Google Drive needs a Google Cloud project, which only the owner can make. It was made on 2026-12-26 and its client ID is in the repo. The Mac and Android met there for real that day.

## In Google Cloud (console.cloud.google.com)

1. Make a project named Collecium. One project for every app and system: the hidden folder should belong to the project.
2. APIs & Services, Library: turn on the **Google Drive API**.
3. Google Auth Platform, Branding: the name and a contact address. No logo: Google reviews an app that has one.
4. Audience: **External**, then **Publish app**. While it's in testing, a sign-in ends after 7 days, and only the accounts under
   Test users get in, the owner's included: the others see "Access blocked".
5. Data Access: add the scope `https://www.googleapis.com/auth/drive.appdata`, and nothing else.
6. Clients, one for each line:

| Type    | Name                         | Holds                                                                                            |
| ------- | ---------------------------- | ------------------------------------------------------------------------------------------------ |
| iOS     | Collecium for Mac and iPhone | bundle ID `io.github.matguitarist.collecium`                                                     |
| Android | Collecium Test               | package `io.github.matguitarist.collecium.test`, the debug key's SHA-1                           |
| Android | Collecium Debug              | package `io.github.matguitarist.collecium.debug`, the debug key's SHA-1                          |
| Android | Collecium                    | package `io.github.matguitarist.collecium`, the release key's SHA-1, once there is a release key |

The debug key's SHA-1: `cd android && ./gradlew -q :app:signingReport`.

## In the repo

- `project.yml`: the iOS client's ID in `GOOGLE_CLIENT_ID`. It isn't a secret. The Android clients' IDs aren't needed.
- `android/app/build.gradle.kts`: `GOOGLE_DRIVE` to `true`.

## Checked, with a made-up collection

On 2026-12-26, with the debug copies on the Mac and a Pixel 7 Pro:

- The Mac and Android see the same folder. Google's pages don't say that two clients of one project share it: they do.
- A deleted game left the phone 8 seconds later, and a game added on the phone was on the Mac after 36, with both open.

Still to check: refusing on Google's page, signing in again after removing Collecium's access in the Google account, and a
photo.
