# QR الشخصي – Personal QR

تطبيق أندرويد أصلي (Native) بلغة **Kotlin** وواجهة **Jetpack Compose (Material 3)** يدعم اللغة العربية واتجاه العرض من اليمين إلى اليسار (**RTL**) بالكامل. يتيح التطبيق إنشاء رمز استجابة سريعة (**QR Code**) لبطاقة تعريف شخصية بصيغة **vCard 3.0** مخزنة بالكامل داخل الرمز نفسه، مما يتيح لأي شخص مسحها بكاميرا هاتفه وحفظ جهة الاتصال مباشرة **دون اتصال بالإنترنت** ودون الحاجة لتثبيت أي تطبيق إضافي.

---

## المزايا الرئيسية

- **تخزين كامل داخل الرمز (vCard 3.0):** لا يعتمد على روابط خارجية أو خوادم؛ جميع بيانات البطاقة مدمجة مباشرة داخل QR بترميز UTF-8.
- **عمل محلي 100% بدون إنترنت:** التوليد، الحفظ، التعديل، التصدير، والمشاركة، والطباعة تتم على الجهاز بالكامل.
- **البيانات الأساسية والاختيارية:**
  - الاسم الكامل (إلزامي)، رقم الهاتف الأساسي (إلزامي مع الحفاظ على صيغة الأرقام المحلية والدولية مثل `010...` و`+2010...`)، المدينة/المحافظة، العنوان التفصيلي.
  - رقم هاتف إضافي، البريد الإلكتروني، الوظيفة، الشركة أو المؤسسة، الموقع الإلكتروني، رابط واتساب، رابط التطبيق الرسمي.
- **الحفظ المحلي عبر DataStore:** حفظ بيانات البطاقة محليًا على الجهاز مع إمكانية العرض والتعديل وإعادة التوليد أو الحذف في أي وقت.
- **تصدير صورة PNG عالية الدقة:** حفظ رمز QR بخلفية بيضاء ونقية وجودة طباعة عالية في مجلد `Pictures/PersonalQR` عبر `MediaStore` (أو عبر منتقي الملفات SAF في الإصدارات الأقدم من Android 10).
- **مشاركة آمنة عبر Sharesheet:** مشاركة صورة QR مع واتساب والتطبيقات المثبتة باستخدام `FileProvider`.
- **الطباعة المباشرة:** دعم معاينة الطباعة والطباعة الفعلية عبر **Android Print Framework** (صفحة بيضاء، رمز QR في المنتصف، الاسم والهاتف أسفله).
- **خصوصية كاملة بدون صلاحيات غير ضرورية:** التطبيق لا يطلب صلاحية `INTERNET` أو `CAMERA` أو الموقع أو جهات الاتصال.

---

## بنية المشروع

```text
app/src/main/java/com/example/
├── MainActivity.kt
├── data/
│   └── CardPreferencesDataSource.kt
├── model/
│   └── PersonalCard.kt
├── printing/
│   └── QrPrintHelper.kt
├── qr/
│   ├── QrCodeGenerator.kt
│   └── VCardGenerator.kt
├── repository/
│   └── PersonalCardRepository.kt
├── ui/
│   ├── components/
│   │   └── CommonComponents.kt
│   ├── navigation/
│   │   └── PersonalQrNavGraph.kt
│   ├── screens/
│   │   ├── CardEditorScreen.kt
│   │   ├── HomeScreen.kt
│   │   ├── QrDisplayScreen.kt
│   │   └── SettingsInfoScreen.kt
│   └── theme/
│       ├── Color.kt
│       ├── Theme.kt
│       └── Type.kt
├── utils/
│   ├── InputValidator.kt
│   ├── QrImageExporter.kt
│   └── ShareHelper.kt
└── viewmodel/
    └── PersonalQrViewModel.kt
```

---

## متطلبات التشغيل والبناء

- **Android Studio:** الإصدار الأحدث (Meerkat / Narwhal أو أحدث)
- **JDK:** Java 11 أو أحدث
- **Gradle:** مضمّن عبر Gradle Wrapper (`./gradlew`)
- **الحد الأدنى لنظام أندرويد:** Android 7.0 (API 24)
- **النسخة المستهدفة:** Android 16 (API 36)

### خطوات البناء عبر الطرفية (CLI)

1. بناء نسخة Debug (APK):
   ```bash
   ./gradlew :app:assembleDebug
   ```
   سيتم إنشاء ملف APK في المسار:
   `app/build/outputs/apk/debug/app-debug.apk`

2. بناء نسخة Release (APK):
   ```bash
   ./gradlew :app:assembleRelease
   ```
   (يتطلب إعداد متغيرات توقيع الإصدار `KEYSTORE_PATH` و`STORE_PASSWORD` و`KEY_PASSWORD` في بيئة البناء، أو البناء عبر Android Studio: **Build > Generate Signed App Bundle / APK**).

3. تشغيل الاختبارات المحلية واختبارات Robolectric:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```

---

## ملاحظات حول توافق قراءة vCard 3.0 بالعربية

- يتم توليد رمز QR بترميز `UTF-8` ومستوى تصحيح أخطاء `ErrorCorrectionLevel.M` وهامش أمان (Quiet Zone) يساوي 4 وحدات لسهولة المسح والطباعة.
- نظرًا لاختلاف قارئات الكاميرا المدمجة في بعض الهواتف القديمة جدًا: قد تحتاج بعض إصدارات أندرويد القديمة التي لا تدعم ترميز UTF-8 الافتراضي في vCard 3.0 إلى تطبيق كاميرا حديث أو Google Lens لقراءة الأحرف العربية، بينما تتعامل الكاميرات الحديثة في Android وiOS مع vCard 3.0 بترميز UTF-8 بشكل طبيعي.
