# watchz — نسخة React Native (كروس-بلاتفورم)

دي النسخة الكروس-بلاتفورم. الواجهة كلها بـ **React Native (TypeScript)**، ومحرك الشير نفسه هو **نفس كود الجافا** اللي في النسخة الأصلية، مش إعادة كتابة.

## ليه React Native؟

قبل ما نختار، شفنا الأرقام: إعلانات الوظائف في ديسمبر 2026 بتطلب React Native حوالي ضعف Flutter، واستخدام المطورين بقى شبه متساوي مع React Native متقدم شوية. وأهم حاجة عملياً هنا: محرك تصوير الشاشة في watchz مكتوب جافا، وفي React Native نفس الكود بيتفضل زي ما هو ويتلف حواليه بواجهة JS.

## إيه اللي شغال وإيه اللي لأ

شغال في التصميم:
- **المضيف**: بيبدأ سيرفرات الشاشة والصوت وسيرفر الـ manifest، بيظهر QR، بيطلب إذن تصوير الشاشة، بيبدأ الخدمة، وبيعد اللي بيتفرجوا كل ثانية.
- **المشاهد**: بيسكان الـ QR أو بيلزق الكود، بيسأل المضيف عن `/api/manifest` عشان يعرف بورت الشاشة وبورت الصوت، وبيفتح شاشة المشاهدة (مشاهدة بس، من غير تحكم).
- **الصوت**: التوك-باك من نفس كود `VoiceChat` و `VoiceServer`.

ناقص بصراحة:
- **iOS**: مفيش. تصوير الشاشة على iOS محتاج `ReplayKit` وموديول native منفصل، ومكتوبش هنا. النسخة دي بتستهدف أندرويد.
- **مشاركة فيديو من الموبايل**: مش موجودة في النسخة دي (موجودة في نسخة الجافا).
- **مفيش بناء أندرويد ولا تجربة على موبايل**: البيئة اللي اتكتب فيها الكود فيها Java 11 ومفيهاش Android SDK، وReact Native 0.76 محتاج Java 17 + Android SDK، فبناء الـ APK مش ممكن هناك. يعني **كود الجافا (الجسر والمحرك) مااتجمعش ولا مرة**، والتطبيق مااشتغلش على موبايل.
- **iOS**: مفيش، زي ما فوق.

## إيه اللي اتجرب فعلاً على النسخة دي

اتجرب في بيئة فيها Node 22 و npm 10 (من غير Android SDK):

| الفحص | النتيجة |
|---|---|
| `npm install` | نجح. الشجرة كاملة، 629 باكدج، من غير أخطاء. `package-lock.json` موجود في الفولدر عشان لو حد نزّل نفس النسخ. |
| `tsc --noEmit` (فحص TypeScript) | **صفر أخطاء** على كل ملفاتنا السبعة (`App.tsx` و `src/`). واتأكدنا إن الفحص بيشتغل بجد: حطينا غلطة متعمدة في ملف، الفحص مسكها، وشلناها. |
| `npx react-native bundle --platform android` | نجح. طلع ملف واحد إنتاجي حجمه 901 كيلوبايت. ده معناه إن كل الـ imports بتتحل وBabel بيترجم الـ TSX صح. |
| بناء APK / تشغيل على موبايل | **ماحصلش**. محتاج Android SDK + Java 17. |

الخلاصة: الجزء اللي بيتكتب بالـ TypeScript (الشاشات والجسر من ناحية JS) اتأكد إنه سليم لغوياً وبيتبني. الجزء اللي بالجافا (الجسر من ناحية أندرويد والمحرك) لسه محتاج بناء عندك في Android Studio.

## إزاي تشغّله

1. نزّل **Node.js 18** أو أحدث، و**Android Studio**.
2. من الفولدر ده:
   ```
   npm install
   npx react-native run-android
   ```
3. لو حصلت مشكلة في الـ Gradle، افتح فولدر `android` في Android Studio وسيبه ينزّل اللي ناقص.

## شكل الفولدرات

```
react-native/
  App.tsx                     نقطة البداية: بيختار الشاشة (رئيسية / مضيف / مشاهد)
  index.js                    تسجيل التطبيق عند React Native
  package.json                المكتبات والأوامر
  app.json                    اسم التطبيق
  babel.config.js             إعداد Babel
  metro.config.js             إعداد Metro (اللي بيجمع ملفات JS)
  tsconfig.json               إعداد TypeScript
  src/
    text.ts                   كل الكلام اللي بيظهر للمستخدم، في مكان واحد
    theme.ts                  الألوان والمقاسات
    native/Watchz.ts          غلاف TypeScript حوالين الموديول الأصلي
    screens/HomeScreen.tsx    شاشة البداية
    screens/HostScreen.tsx    شاشة المضيف: QR، العنوان، عدد اللي بيتفرجوا
    screens/WatchScreen.tsx   شاشة المشاهد: سكان أو لزق كود
  android/
    build.gradle              إعدادات Gradle العامة
    settings.gradle           ربط React Native بالمشروع
    gradle.properties         إعدادات Gradle
    app/build.gradle          إعدادات التطبيق والمكتبات
    app/src/main/AndroidManifest.xml   الأذونات والشاشات والخدمات
    app/src/main/res/         الاسم والثيم والأيقونة
    app/src/main/java/com/wotchz/rn/    كود React Native الأصلي
    app/src/main/java/com/wotchz/app/   محرك الشير (نفس كود نسخة الجافا)
```

## كود الجافا الجديد (com.wotchz.rn)

| الملف | بيعمل إيه |
|---|---|
| `MainActivity.java` | شاشة React Native. مفيش فيها أي منطق تاني. |
| `MainApplication.java` | بيشغّل React Native، وبيضيف `WatchzPackage` عشان الموديول يبان للـ JS. |
| `WatchzModule.java` | الجسر: `startServers`, `requestScreenShare`, `stopShare`, `getStatus`, `qrDataUrl`, `watchFromCode`, `scanQr`. ده أهم ملف في النسخة دي، ومنه تبدأ القراية. |
| `WatchzPackage.java` | بيسجل الموديول عند React Native. |
| `IpUtil.java` | بيجيب عنوان الـ IP بتاع الموبايل عشان يظهر في شاشة المضيف. |

## محرك الشير (com.wotchz.app) — نفس كود نسخة الجافا

`ScreenEncoder`, `ScreenServer`, `VoiceChat`, `VoiceServer`, `ScreenShareService`, `ScreenViewActivity`, `LocalServer`, `PlaySync`, `QrUtil`, `DndHelper`, `ViewerKeepAlive`.

التغيير الوحيد فيهم:
1. `MainActivity.lang()` بقت `Lang.code()` (كلاس صغير جداً في نفس الفولدر) لأن مفيش MainActivity بتاعة WebView في النسخة دي.
2. إشعار الخدمة بيفتح `com.wotchz.rn.MainActivity` بدل شاشة الجافا.

غير كده الكود زي ما هو بالحرف. ده مقصود: أي إصلاح تعمله في محرك الشير هنا، ينفع تنقله لنسخة الجافا والعكس.

## التدفق بالترتيب

```
المضيف:  startServers()  ->  ScreenServer + VoiceServer + LocalServer
                          ->  payload = "WOTCHZ1|screen|token|httpPort|ips||"
                          ->  qrDataUrl(payload)  ->  صورة QR على الشاشة
                          ->  requestScreenShare()  ->  إذن أندرويد  ->  ScreenShareService

المشاهد: scanQr() أو لزق الكود  ->  watchFromCode(code)
                          ->  GET http://host:httpPort/api/manifest?t=token
                          ->  بيقرا "screen" و "voice" من الرد
                          ->  بيفتح ScreenViewActivity (مشاهدة بس)
```
