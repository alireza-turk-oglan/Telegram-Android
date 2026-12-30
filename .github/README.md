<div dir="rtl">

# تلگرام با Tg Tools (غیررسمی)

نسخه‌ای شخصی و **غیررسمی** از تلگرام اندروید، با یک دانلود منیجر و چند ابزار کوچک.

> این برنامه ساخت تلگرام نیست و تلگرام آن را تأیید یا پشتیبانی نمی‌کند. نسخهٔ رسمی را از سایت خود تلگرام بگیرید:
>
> https://telegram.org/android

## قابلیت‌ها

همهٔ امکانات تلگرام سر جایشان هستند و این‌ها اضافه شده‌اند.

### مدیریت دانلود

- نمایش سرعت، زمان باقی‌مانده و صف
- توقف، ادامه و لغو، برای یک فایل یا همه
- انتخاب تعداد دانلود هم‌زمان برای فایل‌های بزرگ
- رفتن به پیام اصلی و ذخیره در گوشی
- شروع دوباره با فایل جدید، اگر فرستنده فایل پیام را هنگام دانلود عوض کند

### منوی پیام

- **دانلود** برای عکس، فیلم، گیف، استیکر، ویس، موزیک و فایل، تکی یا چند پیام با هم
- **کپی قسمتی از متن** به‌جای کپی کل پیام

### پروفایل و مخاطبین

- نمایش آیدی عددی کاربر، گروه و چنل، به همان شکلی که ربات‌ها استفاده می‌کنند، با کپی در یک لمس
- علامت دو فلش کنار مخاطبی که شما هم در مخاطبینش هستید
- روشن و خاموش کردن هر دو از تنظیمات

### آپدیت

- بررسی، دانلود و نصب نسخهٔ جدید از داخل برنامه
- علامت روی دکمهٔ تنظیمات، وقتی نسخهٔ جدید آماده است
- بررسی کد جدید تلگرام هر ۶ ساعت و ترکیب خودکار آن، اگر تداخلی نباشد

متن این بخش‌ها فارسی و انگلیسی است و از زبان برنامه پیروی می‌کند.

## ابزارها کجا هستند؟

اول صفحهٔ تنظیمات، زیر «بررسی آپدیت»، در این بخش:

</div>

```
Tg Tools
```

<div dir="rtl">

## شمارهٔ نسخه

سه عدد اول، نسخهٔ تلگرام است و عدد آخر، شمارهٔ بیلد ما روی همان نسخه:

</div>

```
13.5.0.1
```

<div dir="rtl">

## ساختن برنامه

بیلد در بخش Actions گیت‌هاب اجرا می‌شود. برای ساختن نسخهٔ خودتان، ریپو را فورک کنید و این موارد را در بخش Secrets بسازید:

</div>

| Secret | |
| --- | --- |
| `API_ID`, `API_HASH` | https://my.telegram.org |
| `GOOGLE_SERVICES_JSON` | Firebase, package `org.telegram.messenger` |
| `RELEASE_KEYSTORE_BASE64` | Your signing key, in Base64 |
| `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, `RELEASE_KEY_ALIAS` | Of that key |

<div dir="rtl">

بعد workflow زیر را اجرا کنید:

</div>

```
Build APK
```

<div dir="rtl">

اگر نسخهٔ خودتان را پخش می‌کنید، طبق خواستهٔ تلگرام اسم و لوگوی خودتان را بگذارید، روشن بگویید که غیررسمی است و کدش را هم منتشر کنید.

## کد ما کجاست؟

</div>

| Folder | |
| --- | --- |
| `org/alireza/downloads` | Download manager |
| `org/alireza/tools` | Tg Tools, IDs, contacts, partial copy |
| `org/alireza/updates` | In-app updates |

<div dir="rtl">

بقیهٔ کد از ریپوی تلگرام است و فقط چند خط اتصال به آن اضافه شده.

## مجوز

بر پایهٔ کد متن‌باز تلگرام، با همان مجوز [GPL v2](../LICENSE).

https://github.com/TelegramMessenger/Telegram-Android

</div>

---

## English

An **unofficial** personal build of Telegram for Android. It is not made, endorsed or supported by Telegram; the official app is at https://telegram.org/android.

It adds a download manager (speed, queue, pause and resume), "Download" and "Copy part of text" in the message menu, numeric IDs in profiles, a sign for mutual contacts, and in-app updates. The additions are in Settings under **Tg Tools**, in English and Persian.

Based on [Telegram for Android](https://github.com/TelegramMessenger/Telegram-Android) and licensed under [GPL v2](../LICENSE).
