# Firebase Android SDK & Authentication Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Integrate Firebase into the Android project, configure the Google Services plugin, and wire up the UI screens for Email/Password Authentication.

**Architecture:** We will use the Firebase CLI to register the Android app and generate `google-services.json`. Then we will update the Gradle scripts to add Firebase BoM and Auth SDKs. Finally, we will implement the auth logic in `SignInActivity` and `SignUpActivity`.

**Tech Stack:** Firebase CLI, Kotlin, Firebase Auth Android SDK.

**Spec:** Integrate Firebase into the existing Android UI.

## Global Constraints

- Android app package name is `com.example.eldroid_draft`.
- We cannot build/run Gradle tasks locally due to missing `JAVA_HOME`, so compilation testing will be manual (by the human partner).

---

### Task 1: Register Android App & Config

**Files:**
- Create: `app/google-services.json`

- [ ] **Step 1: Create Android app in Firebase**
Run: `firebase apps:create ANDROID eldroid --package-name com.example.eldroid_draft`
Expected: Outputs an App ID.

- [ ] **Step 2: Download google-services.json**
Run: `firebase apps:sdkconfig ANDROID <APP_ID> --out app/google-services.json`
Expected: `app/google-services.json` is created.

### Task 2: Configure Gradle Dependencies

**Files:**
- Modify: `build.gradle.kts` (Project level)
- Modify: `app/build.gradle.kts` (App level)

- [ ] **Step 1: Add Google Services plugin to project Gradle**
Add `id("com.google.gms.google-services") version "4.4.0" apply false` to the plugins block.

- [ ] **Step 2: Apply plugin and add dependencies to app Gradle**
Add `id("com.google.gms.google-services")` to app plugins.
Add dependencies:
```kotlin
implementation(platform("com.google.firebase:firebase-bom:32.7.0"))
implementation("com.google.firebase:firebase-auth")
implementation("com.google.firebase:firebase-firestore")
```

### Task 3: Implement Sign Up Logic

**Files:**
- Modify: `app/src/main/java/com/example/eldroid_draft/SignUpActivity.kt`

- [ ] **Step 1: Wire up Firebase Auth**
Initialize `FirebaseAuth`. On "Sign up" button click, validate inputs (password match, fields not empty), then call `createUserWithEmailAndPassword`.

- [ ] **Step 2: Handle success/failure**
On success, show a Toast and `finish()` to return to SignIn. On failure, show a Toast with the error.

### Task 4: Implement Sign In Logic

**Files:**
- Modify: `app/src/main/java/com/example/eldroid_draft/SignInActivity.kt`

- [ ] **Step 1: Wire up Firebase Auth**
Initialize `FirebaseAuth`. On "Sign in" button click, validate inputs, then call `signInWithEmailAndPassword`.

- [ ] **Step 2: Handle success/failure**
On success, show a Toast and navigate to `MainActivity` (Welcome Screen). On failure, show a Toast.
