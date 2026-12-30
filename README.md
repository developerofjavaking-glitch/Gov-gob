# Explorer — Unity Mobile FPS Open World Project

- **App Name:** `Explorer`
- **Package Name:** `com.explorer.xnxxmnxx.bd`
- **App Icon:** `Assets/Icons/ExplorerLogo.png` (ক্লাসিক কম্পাস + সিটি স্কাইলাইন লোগো)
- **World Map:** `Assets/Models/big_city_unity_map.glb` (320×320m, Y-up, 1m স্কেল)

## ১. GitHub Actions থেকে সরাসরি APK বিল্ড করার নিয়ম
1. এই ফোল্ডারের সব ফাইল (`.github/workflows/build-android.yml` সহ) আপনার নতুন GitHub Repository-তে পুশ করুন।
2. GitHub Repository-এর **Settings → Secrets and variables → Actions → New repository secret** এ গিয়ে নিচের ৩টি Secret যোগ করুন (Unity Personal ফ্রি লাইসেন্স দিয়েই হবে):
   - `UNITY_LICENSE` — আপনার Unity `.ulf` লাইসেন্স ফাইলের সম্পূর্ণ কনটেন্ট
   - `UNITY_EMAIL` — Unity অ্যাকাউন্টের ইমেইল
   - `UNITY_PASSWORD` — Unity অ্যাকাউন্টের পাসওয়ার্ড
3. এরপর GitHub-এর **Actions** ট্যাবে গিয়ে **Build Explorer Android APK** রান করুন (অথবা `main` ব্রাঞ্চে যেকোনো পুশ করলেই স্বয়ংক্রিয়ভাবে চলবে)।
4. বিল্ড শেষ হলে **Artifacts → Explorer-Android-APK** থেকে সরাসরি `Explorer.apk` ডাউনলোড করে মোবাইলে ইনস্টল করুন!

## ২. লোকালি Unity Editor-এ চালানোর নিয়ম
1. Unity Hub থেকে `CityOpenWorld_Unity` ফোল্ডারটি খুলুন (`Unity 2022.3 LTS` বা নতুন ভার্সন)।
2. **`Tools → City Open World → Build Playable Scene`** ক্লিক করলেই `Explorer` নাম, প্যাকেজ আইডি `com.explorer.xnxxmnxx.bd`, লোগো, কলাইডার, মোবাইল HUD, ট্রাফিক, মিনিম্যাপ ও কালেক্টিবলস সহ পুরো সিন তৈরি হয়ে যাবে।
