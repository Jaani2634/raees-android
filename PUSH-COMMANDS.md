# Raees Android - GitHub push commands

gh CLI is VM par login nahi hai, is liye push yahan se nahi hua.
Repo files tayyar hain: `workspace/goals/jarvis-personal-ai-assistant-on-sydney-vps/files/raees-android/`

## Repo banana aur push karna (laptop ya logged-in machine se)

```bash
cd raees-android
git init
git add .
git commit -m "Raees Android v0.1.0: Jarvis assistant + launcher, online/offline voice"
gh repo create Jaani2634/raees-android --public --source=. --remote=origin --push
```

Agar repo pehle se bana ho to:

```bash
cd raees-android
git init
git add .
git commit -m "Raees Android v0.1.0: Jarvis assistant + launcher, online/offline voice"
git branch -M main
git remote add origin https://github.com/Jaani2634/raees-android.git
git push -u origin main
```

## Release kaise bane

`main` par push karte hi GitHub Actions workflow `.github/workflows/build-apk.yml`
chalta hai, debug APK banta hai aur `v0.1.0` release me attach hota hai.
Release page: https://github.com/Jaani2634/raees-android/releases/tag/v0.1.0

Workflow ko haath se bhi chala sakte hain: repo ke Actions tab me
"Build Raees APK" par "Run workflow" karein.

## Local build check

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

JDK 17 chahiye. Android SDK GitHub Actions khud setup karta hai.
