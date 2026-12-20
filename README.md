# Finora for Android

Finora is a native Kotlin/Jetpack Compose family finance tracker. Firebase Authentication handles email/password accounts, Firestore stores the shared household records, and Room is the on-device/offline cache. No bank, UPI, SMS, contact, location, or automatic transaction import is included. Receipt text can optionally be read on-device to suggest an amount and date; the selected image is never uploaded or saved.

## Project identity

- App name: **Finora**
- Namespace / application ID: `com.ultrahacker.finora`
- UI: Jetpack Compose + Material 3
- Architecture: ViewModel + Room + Firebase Authentication/Firestore
- Minimum Android: API 26; compile/target SDK: 35

## Firebase setup

1. `app/google-services.json` must be the Firebase Android client config for package `com.ultrahacker.finora`.
2. In Firebase Console → Authentication → Sign-in method, enable **Email/Password** and **Google**. Add the app's debug and release SHA-1 fingerprints in Project settings → Your apps, then download a fresh `google-services.json` for `com.ultrahacker.finora`. Create the Standard Firestore **`(default)`** database.
3. Publish `firestore.rules` in Firestore → Rules and the configured invite-query index (or run `firebase deploy --project finora-913377 --only firestore:rules,firestore:indexes`). The app targets the default database and does not use Firebase Storage, so a Storage billing-plan upgrade is not required.
4. For invite email delivery, install Firebase's Trigger Email extension and configure an SMTP provider in the extension settings. It watches the `mail` collection written by Finora. This server-side extension requires the Blaze plan and may incur Google Cloud/email provider charges; without it, invites still appear in Finora but no invite email is sent. Never put SMTP credentials in the Android app.
5. Email/password registration sends a Firebase verification link and defers household creation until the user verifies and signs in again. Google sign-in uses Credential Manager and requires Google authentication to be enabled plus the Firebase web OAuth client ID in `google-services.json`. A member invite stores the required name, email, mobile number and relation. The invitee signs in with the invited email and accepts in Finora. Email verification is required; mobile is matched to the invite record but is not phone-OTP verified. Existing users can accept invites too; each joined household is retained and can be switched in Settings.
6. Firestore listener snapshots populate Room; changes are written to Room and Firestore. Household records are shared with authenticated members. The user's email/password is handled by Firebase Auth, not stored in Room.

## Build and Firebase App Distribution

Open the repository in Android Studio (current stable) with Android SDK 35 installed, or use `gradle :app:assembleDebug`. GitHub Actions builds a debug APK and uploads `finora-debug-apk`. For Firebase App Distribution, configure repository variable `FIREBASE_APP_ID`, variable `FIREBASE_TESTER_GROUPS` (comma-separated group aliases), and secret `FIREBASE_SERVICE_CREDENTIALS` (raw service-account JSON contents). Then use **Actions → Android build → Run workflow** and enable **Upload the built APK to Firebase App Distribution**. Never commit service-account credentials or share them in chat. Distribution sends testers an install invitation; Android still requires the user to accept/install the app.

## App features

- Dashboard with Indian financial-year month navigation, family filter, monthly income/expenses/savings rate, budget remaining, category spending, six-month trends, member splits, recent transactions and reminders.
- Manual add/edit/delete for income, expenses and transfers. Shared expenses support equal, percentage and custom splits with validation. Transfers affect account balances but not household income/expense totals.
- Cash, Bank, UPI, Wallet and Credit Card accounts, opening balances, monthly/category/member budgets, custom categories, recurring reminders, custom-range reports and CSV export.
- Mandatory family-invite fields: name, email, mobile and relation; invitations are stored in Firestore and surfaced inside Finora when the invited account signs in with the matching email. The invite stays pending until explicitly accepted.
- Each household starts with Account, UPI, Credit Card, Cash and Wallet payment methods. A signed-in member can add transactions only for their own profile; shared beneficiary splits can still include other family members.
- Hindi/English primary navigation/dashboard labels. No sample financial totals are seeded; the initial local profile and zero-balance cash account are setup defaults.
