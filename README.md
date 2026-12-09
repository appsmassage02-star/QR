# QR الشخصي – Personal QR

تطبيق أندرويد أصلي (Native) بلغة **Kotlin** وواجهة **Jetpack Compose (Material 3)** يدعم اللغة العربية واتجاه العرض من اليمين إلى اليسار (**RTL**) بالكامل. يتيح التطبيق إنشاء رمز استجابة سريعة (**QR Code**) لبطاقة تعريف شخصية بصيغة **vCard 3.0** مخزنة بالكامل داخل الرمز نفسه، مما يتيح لأي شخص مسحها بكاميرا هاتفه وحفظ جهة الاتصال مباشرة **دون اتصال بالإنترنت** ودون الحاجة لتثبيت أي تطبيق إضافي.

---

## المزايا الرئيسية

- **تخزين كامل داخل الرمز (vCard 3.0):** لا يعتمد على روابط خارجية أو خوادم؛ جميع بيانات البطاقة مدمجة مباشرة داخل QR بترميز UTF-8 ودعم طي الأسطر الطويلة وفق RFC 2426 دون قطع أحرف UTF-8.
- **عمل محلي 100% بدون إنترنت:** التوليد، الحفظ، التعديل، التصدير، والمشاركة، والطباعة تتم على الجهاز بالكامل بدون أي صلاحيات إنترنت أو كاميرا أو موقع أو جهات اتصال.
- **البيانات الأساسية والاختيارية:**
  - الاسم الكامل (إلزامي)، رقم الهاتف الأساسي (إلزامي مع الحفاظ على صيغة الأرقام المحلية والدولية مثل `010...` و`+2010...`)، المدينة/المحافظة، العنوان التفصيلي.
  - رقم هاتف إضافي، البريد الإلكتروني، الوظيفة، الشركة أو المؤسسة، الموقع الإلكتروني، رابط واتساب، رابط التطبيق الرسمي.
- **ملاحظة اختيارية للعرض والطباعة فقط:**
  - إمكانية إضافة ملاحظة متعددة الأسطر مع اختيار موضعها (**فوق QR** أو **أسفل QR**).
  - لا تُضاف الملاحظة مطلقًا إلى محتوى vCard داخل QR.
  - عند عدم وجود ملاحظة يُعرض ويُطبع ويُصدّر رمز QR وحده فقط دون أي بيانات شخصية خارجه.
- **محرك رسم موحّد (`QrCardRenderer`):** المعاينة داخل التطبيق، وتصدير PNG إلى المعرض (`MediaStore`) أو عبر منتقي الملفات (`SAF`)، والمشاركة عبر `FileProvider`، والطباعة عبر **Android Print Framework** تستخدم كلها نفس منطق الرسم الموحّد.
- **الخصوصية والنسخ الاحتياطي:** البيانات محفوظة محليًا في **DataStore Preferences** (تخزين داخلي معزول للتطبيق بدون تشفير إضافي على مستوى التطبيق)، مع تعطيل النسخ الاحتياطي السحابي ونقل الجهاز (`android:allowBackup="false"` وقواعد الاستثناء في `backup_rules.xml` و`data_extraction_rules.xml`).

---

## متطلبات البناء والتشغيل

- **Android Studio:** الإصدار الأحدث المتوافق مع AGP 9.1.1 (مثل Android Studio Narwhal أو أحدث)
- **JDK:** **Java 21** (مطلوب لتشغيل Gradle 9.3.1 وAGP 9.1.1؛ مع استهداف Java 11 bytecode في التطبيق)
- **Gradle Wrapper:** Gradle `9.3.1` (`gradlew` و`gradlew.bat`)
- **الحد الأدنى لنظام أندرويد:** Android 7.0 (API 24)
- **النسخة المستهدفة:** Android 16 (API 36)

### تجهيز مفتاح Debug عند الاستنساخ محليًا لأول مرة

في حال عدم وجود ملف `debug.keystore` في جذر المشروع بعد الاستنساخ من GitHub:

**على Linux / macOS:**
```bash
if [ -f debug.keystore.base64 ]; then
  base64 -d debug.keystore.base64 > debug.keystore
else
  keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi
```

**على Windows (PowerShell):**
```powershell
keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

### أوامر البناء والاختبار

**على Linux / macOS:**
```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

**على Windows (CMD / PowerShell):**
```bat
gradlew.bat testDebugUnitTest
gradlew.bat assembleDebug
```

مسار ملف Debug APK الناتج:
`app/build/outputs/apk/debug/app-debug.apk`

---

## ملاحظات حول توافق vCard 3.0 بالعربية

- يتم توليد رمز QR بترميز `UTF-8` ومستوى تصحيح أخطاء `ErrorCorrectionLevel.M` وهامش أمان (Quiet Zone) يساوي 4 وحدات لسهولة المسح والطباعة.
- عند تجاوز سعة QR القصوى يعرض التطبيق رسالة خطأ واضحة بالعربية دون تعطل.
- تبقى ملاحظة توافق قارئات الكاميرا القديمة للأحرف العربية بدون تغيير: كاميرات Android الحديثة وGoogle Lens وiOS تدعم UTF-8 في vCard 3.0، بينما قد تتطلب الأجهزة القديمة جدًا قارئًا حديثًا.
