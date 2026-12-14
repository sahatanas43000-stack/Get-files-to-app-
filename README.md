# Get Files to App

Android app: pick your files (ZIP ok) → an AI (any OpenAI-compatible free API) writes a complete Android project → save it as a ZIP or push it straight to a GitHub repo, where GitHub Actions builds the APK and publishes it under **Releases → latest**.

## Setup in the app (Settings)
- **AI Base URL** (OpenAI-compatible, e.g. `https://…/v1`), **API key**, **Model name**
- **GitHub token** (repo write + workflows) and **repo** as `owner/name` for one-tap push

Keys stay on your phone and are never in this repo.

## Build
Every push to `main` builds the APK and updates the `latest` release automatically.
