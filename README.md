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
2. In Firebase Console, enable **Email/Password** under Authentication. This build targets the Firestore Native database `ai-studio-android-promptfl-784d1c15-252b-4af0-9c97-94d14f96a053` in `asia-east1`; it uses the Enterprise edition and realtime updates. Scheduled backups are currently disabled.
3. Publish `firestore.rules` in Firestore → Rules and the configured invite-query index (or select your Firebase project with the Firebase CLI and run `firebase deploy --project finora-91337 --only firestore:rules,firestore:indexes`). The app currently has no file-attachment feature and does not use Firebase Storage, so a Storage billing-plan upgrade is not required.
4. New users create a Firebase account and household. A member invite stores the required name, email, mobile number and relation. The invitee opens Finora and signs in with the invited email; Finora finds the pending invite and asks them to accept it before activating the profile. Email verification is required, while mobile is matched to the invite record but is not phone-OTP verified.
5. Firestore listener snapshots populate Room; changes are written to Room and Firestore. A household's records are shared with authenticated members. The user's email/password is handled by Firebase Auth, not stored in Room.

## Build and Firebase App Distribution

Open the repository in Android Studio (current stable) with Android SDK 35 installed, or use `gradle :app:assembleDebug`. GitHub Actions builds a debug APK and uploads `finora-debug-apk`. For Firebase App Distribution, configure repository variable `FIREBASE_APP_ID`, variable `FIREBASE_TESTER_GROUPS` (comma-separated group aliases), and secret `FIREBASE_SERVICE_CREDENTIALS` (raw service-account JSON contents). Then use **Actions → Android build → Run workflow** and enable **Upload the built APK to Firebase App Distribution**. Never commit service-account credentials or share them in chat. Distribution sends testers an install invitation; Android still requires the user to accept/install the app.

## App features

- Dashboard with Indian financial-year month navigation, family filter, monthly income/expenses/savings rate, budget remaining, category spending, six-month trends, member splits, recent transactions and reminders.
- Manual add/edit/delete for income, expenses and transfers. Shared expenses support equal, percentage and custom splits with validation. Transfers affect account balances but not household income/expense totals.
- Cash, Bank, UPI, Wallet and Credit Card accounts, opening balances, monthly/category/member budgets, custom categories, recurring reminders, custom-range reports and CSV export.
- Mandatory family-invite fields: name, email, mobile and relation; invitations are stored in Firestore and surfaced inside Finora when the invited account signs in with the matching email. The invite stays pending until explicitly accepted.
- Each household starts with Account, UPI, Credit Card, Cash and Wallet payment methods. A signed-in member can add transactions only for their own profile; shared beneficiary splits can still include other family members.
- Hindi/English primary navigation/dashboard labels. No sample financial totals are seeded; the initial local profile and zero-balance cash account are setup defaults.
