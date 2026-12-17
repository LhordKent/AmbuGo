# Firebase Project Setup Plan

> **For agentic workers:** This plan involves web console actions that cannot be fully automated via the CLI. The human partner will execute the console steps, and the agent can assist with the local CLI initialization (`firebase init`).

**Goal:** Create a Firebase project, enable Email/Password Authentication, enable Firestore Database, and initialize the project locally.

**Architecture:** Firebase Console for backend provisioning, Firebase CLI for local project linkage.

**Tech Stack:** Firebase Console, Firebase CLI, Android (Kotlin/XML)

---

### Task 1: Create Firebase Project (Web Console)

*This task must be done by the human partner.*

- [ ] **Step 1:** Go to the [Firebase Console](https://console.firebase.google.com/).
- [ ] **Step 2:** Click **"Add project"** (or "Create a project").
- [ ] **Step 3:** Enter a project name (e.g., `Eldroid`).
- [ ] **Step 4:** Choose whether to enable Google Analytics (optional, you can turn it off for now).
- [ ] **Step 5:** Click **"Create Project"** and wait for it to finish.

### Task 2: Enable Authentication (Web Console)

*This task must be done by the human partner.*

- [ ] **Step 1:** In your new project dashboard, click **"Authentication"** in the left sidebar (under "Build").
- [ ] **Step 2:** Click **"Get Started"**.
- [ ] **Step 3:** Under the "Sign-in method" tab, click on **"Email/Password"**.
- [ ] **Step 4:** Toggle "Enable" on, and click **Save**.

### Task 3: Enable Firestore Database (Web Console)

*This task must be done by the human partner.*

- [ ] **Step 1:** In the left sidebar, click **"Firestore Database"** (under "Build").
- [ ] **Step 2:** Click **"Create database"**.
- [ ] **Step 3:** Select a location (the default is usually fine) and click **Next**.
- [ ] **Step 4:** Choose **"Start in test mode"** (this allows you to read/write for 30 days without complex rules during development) and click **Enable**.

### Task 4: Initialize Firebase Locally (CLI)

*This task can be done by the agent once Tasks 1-3 are complete.*

**Files:**
- Create: `firebase.json`, `.firebaserc`

- [ ] **Step 1: Link local project to Firebase**
Run: `firebase init`
Select: `Firestore` and `Emulators` (optional).
Select the project created in Task 1.
