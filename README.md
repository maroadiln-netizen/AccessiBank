# AccessiBank

**AccessiBank: Enhancing Digital Inclusion in Banking Applications** is an accessibility-first Android banking application. Every core flow is designed to work with assistive technology from the start, rather than as an afterthought: voice feedback, haptic confirmation, high-contrast mode, and full screen-reader support ship alongside the banking features.

Built as an academic project (November 2025), the app targets WCAG 2.1 Level AA and was validated with 26 test cases at a 100% pass rate.

## Features

### Banking

- Registration and login with email verification, PIN setup/entry, and optional biometric authentication
- Dashboard with live account balance and recent transactions
- Money transfers between accounts using atomic Firestore transactions
- Beneficiary management (add, edit, delete, pay)
- Virtual card creation and management
- Debit orders (recurring payments)
- Spending (EAP) limits enforced before transactions
- Real-time balance and transaction updates via Firestore listeners
- Push notifications for incoming transactions (Firebase Cloud Messaging)

### Security

- Multi-layer authentication: email verification → PIN → optional biometrics
- PIN stored with AndroidX Security Crypto encrypted storage
- Duress PIN support
- MFA verification flow
- Firestore security rules (`firestore.rules`) for server-side access control
- Atomic transfers that prevent race conditions and double-spend

### Accessibility

- Text-to-speech voice feedback for critical actions (lazy-initialized, queued announcements)
- Haptic vibration patterns for confirmations and errors
- High-contrast mode, independent of (and taking precedence over) dark mode
- Full TalkBack compatibility, including status announcements and skip navigation
- Contextual help dialogs and inline term definitions
- Configurable text spacing, font scaling, and light/dark themes

## Tech stack

| Layer         | Technology                                                                                             |
| ------------- | ------------------------------------------------------------------------------------------------------ |
| Language      | Kotlin                                                                                                 |
| UI            | Android Views (XML + ViewBinding) and Jetpack Compose (Material 3)                                     |
| Architecture  | Activities + ViewModels + LiveData                                                                     |
| Backend       | Firebase Firestore, Firebase Auth, Firebase Cloud Messaging, Cloud Functions (Node.js in `functions/`) |
| Local storage | AndroidX Security Crypto, Room                                                                         |
| Build         | Gradle (Kotlin DSL), AGP with version catalog (`gradle/libs.versions.toml`)                            |

- **Min SDK:** 24 (Android 7.0)
- **Target SDK:** 36
- **Package:** `com.example.accessibank`

## Project structure

```
app/src/main/java/com/example/accessibank/
├── accessibility/   # TTS, haptics, status announcements, contextual help, skip nav
├── firestore/       # models, repositories and UI for Firestore-backed features
├── notification/    # FCM messaging service
├── security/        # PIN, biometrics, encryption helpers
├── session/         # session/auth state management
├── ui/              # theme and shared UI
└── utils/           # helpers
functions/           # Firebase Cloud Functions (Node.js)
firestore.rules      # Firestore access rules
firestore.indexes.json
```

## Getting started

1. Open the project in Android Studio (Giraffe or newer recommended).
2. Create `local.properties` in the project root with your SDK path:
   ```
   sdk.dir=/path/to/Android/Sdk
   ```
3. `app/google-services.json` is included so the Firebase project links out of the box. Replace it with your own Firebase configuration if you deploy your own backend.
4. Build and install:
   ```bash
   ./gradlew assembleDebug
   ./gradlew installDebug
   ```
5. (Optional) Deploy the backend:
   ```bash
   firebase deploy --only firestore:rules,functions
   ```

Requirements: JDK 11+, Android SDK 36, an Android device or emulator running Android 7.0+.

## Testing

- 26 test cases executed with a 100% pass rate (functional, security, and accessibility testing)
- WCAG 2.1 Level AA compliance verified with the Android Accessibility Scanner plus manual TalkBack testing
- Unit and instrumented test stubs live under `app/src/test` and `app/src/androidTest`

## Team

Mohale Serote, Lodewikus, Tshegofatso, Tumisho, Deps

## Roadmap

Documented in _Deliverable 6: Conclusion and Recommendations_: voice commands, braille display support, a simplified cognitive mode, multi-language support for South Africa's official languages, PWA expansion, and a microservices backend.

---

_This is an academic project. It is not affiliated with any bank and should not be used for real financial transactions without a production security review._
