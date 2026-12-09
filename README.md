# پله — فاکتور و انبار (نسخه‌ی ۱٫۵)

- **نسخه‌ی نصب‌شونده (PWA):** با GitHub Pages منتشر می‌شود؛ آدرس را در Chrome گوشی باز کنید و «نصب برنامه» را بزنید.
- **APK آزمایشی:** با هر Push، تب Actions ← «Build APK» ← Artifacts ← `pelleh-apk`.
- **نسخه‌ی امضاشده برای کافه‌بازار:**
  1. یک بار «Make keystore (run once)» را اجرا کنید و فایل‌های `pelleh-keystore-KEEP-SAFE` را دانلود و **جای امن** نگه دارید (گم شود دیگر نمی‌توانید برنامه را به‌روزرسانی کنید).
  2. Settings ← Secrets and variables ← Actions ← New repository secret: چهار مورد بسازید: `KEYSTORE_BASE64` (محتوای `keystore.b64`)، `KEYSTORE_PASSWORD`، `KEY_PASSWORD`، `KEY_ALIAS` (مقادیر داخل `passwords.txt`).
  3. «Build signed release» را اجرا کنید و `pelleh-release-apk` را بگیرید.
- اشتراک و ۲۰۰ فاکتور رایگان: `android/BAZAAR-FA.md`.
