# Rapt Android Thin Native Shell (PUBLIC REPO — ZERO SECRETS EVER)

1. THIS REPOSITORY IS PUBLIC. ZERO signing keystores (`.jks`/`.keystore`), Google Play service-account JSONs, or API secrets may EVER be committed. Release signing runs exclusively in GitHub Actions Protected Environments.
2. Wraps `https://raptcards.com` in a thin native shell exposing Camera, Share Sheet, Haptics, Push Notifications, and ARCore/SceneViewer fallback while keeping 95% of UI/storefront logic on the web.
3. No direct pushes to `main` after bootstrap. Feature work lands via PR after cross-family audit and green CI.
