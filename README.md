# Finora for Android

Finora is a native Kotlin/Jetpack Compose family finance tracker. It uses Room for local persistence and a single-device household model. No bank, UPI, SMS, email, contact, location, receipt OCR, or automatic transaction import is present.

## Project identity

- App name: **Finora**
- Namespace / application ID: `com.ultrahacker.finora`
- UI: Jetpack Compose + Material 3
- Architecture: Activity + ViewModel + Room DAO/database, with Flow-backed state
- Minimum Android: API 26; compile/target SDK: 35

## Build

Open the repository in Android Studio (current stable) with Android SDK 35 installed, allow Gradle sync, then run the `app` configuration or use `gradle :app:assembleDebug` from an environment with Gradle installed. The GitHub Actions workflow at `.github/workflows/android-build.yml` installs JDK 17, Gradle 8.9, and Android SDK 35, builds the debug APK, and uploads it as the `finora-debug-apk` artifact. For Firebase App Distribution, configure the repository variable `FIREBASE_APP_ID` (the Android app ID from Firebase), the variable `FIREBASE_TESTER_GROUPS` (comma-separated tester group aliases), and the secret `FIREBASE_SERVICE_CREDENTIALS` (service-account JSON contents). Then run **Actions → Android build → Run workflow** and enable **Upload the built APK to Firebase App Distribution**. Do not commit service-account credentials or send them in chat. Firebase App Distribution only distributes the APK; Firebase Authentication/Firestore cloud data sync is not integrated in this app yet. The sandbox used to prepare this source did not include Gradle or an Android SDK, so an APK could not be built or emulator-tested locally.

## Included flows

- Dashboard with Indian financial-year month navigation, family filter, monthly income/expenses/savings rate, budget remaining, expense categories, six-month income/expense trend, shared/personal totals, member splits, recent entries, and reminders.
- Add, edit, delete, search, and filter income, expense, and transfer entries. Shared expenses support equal, percentage, and custom-amount splits with allocation validation. Transactions are only persisted after tapping **Save transaction**.
- Cash, Bank, UPI, Wallet, and Credit Card accounts with opening balances and balances derived from entries. Transfers affect account balances only and never household income/expense totals.
- Member profile add/edit/remove, monthly category/household/member budgets, custom categories, one-time/monthly/yearly bill reminders, custom-range reports, and CSV document export.
- Optional receipt image/PDF attachment through Android's system document picker; no broad storage permission is requested.
- Hindi/English primary navigation and dashboard labels; language selection is stored locally. All finance data and app settings stay on-device. Household data can be explicitly deleted in Settings.

There is intentionally no invite, multi-device sync, or fake/sample financial data. Default categories, a starter “You” household profile, and a zero-opening-balance Cash account are initialized only to make the first manual entry usable.
