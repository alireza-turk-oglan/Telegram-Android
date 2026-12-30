package org.alireza.downloads;

import static org.alireza.tools.Texts.pick;

/** Texts of the download manager. Kept out of strings.xml so that merging new Telegram versions stays easy. */
final class DownloadTexts {

    private DownloadTexts() {}

    static String title() { return pick("Download Manager", "مدیریت دانلود"); }
    static String info() { return pick("Speed, queue and saved files", "سرعت، صف و فایل‌ها"); }
    static String parallel() { return pick("Simultaneous downloads", "دانلود هم‌زمان"); }
    static String parallelInfo() { return pick("Large files (over 20 MB) loaded at once from each Telegram server. The rest wait in the queue.", "تعداد فایل‌های بزرگ (بیشتر از ۲۰ مگابایت) که هم‌زمان از هر سرور تلگرام دانلود می‌شوند. بقیه در صف می‌مانند."); }
    static String auto() { return pick("Auto", "خودکار"); }
    static String downloading() { return pick("Downloading", "در حال دانلود"); }
    static String finished() { return pick("Finished", "تمام‌شده"); }
    static String pauseAll() { return pick("Pause all", "توقف همه"); }
    static String resumeAll() { return pick("Resume all", "ادامهٔ همه"); }
    static String clearList() { return pick("Clear list", "پاک کردن لیست"); }
    static String empty() { return pick("Files you download from chats appear here.", "فایل‌هایی که از چت‌ها دانلود می‌کنی اینجا می‌آیند."); }
    static String idle() { return pick("No active downloads", "دانلود فعالی نیست"); }
    static String paused() { return pick("Paused", "متوقف"); }
    static String waiting() { return pick("Waiting", "در صف"); }
    static String pause() { return pick("Pause", "توقف"); }
    static String resume() { return pick("Resume", "ادامه"); }
    static String open() { return pick("Open", "باز کردن"); }
    static String download() { return pick("Download", "دانلود"); }
    static String pauseDownload() { return pick("Pause download", "توقف دانلود"); }
    static String queued(int count) { return count == 1 ? pick("Added to downloads", "به دانلودها اضافه شد") : pick(count + " files added to downloads", count + " فایل به دانلودها اضافه شد"); }
    static String replaced() { return pick("The file was changed. The new one replaces it in downloads.", "فایل این پیام عوض شد. فایل جدید جایش را در دانلودها گرفت."); }
    static String failed(int count) { return count == 1 ? pick("The file could not be downloaded", "فایل دانلود نشد") : pick(count + " files could not be downloaded", count + " فایل دانلود نشد"); }
    static String save() { return pick("Save to phone", "ذخیره در گوشی"); }
    static String saved() { return pick("Saved to phone", "در گوشی ذخیره شد"); }
    static String showInChat() { return pick("Show in chat", "نمایش در چت"); }
    static String cancel() { return pick("Cancel download", "لغو دانلود"); }
    static String delete() { return pick("Delete file", "حذف فایل"); }
    static String file() { return pick("File", "فایل"); }
    static String left(String time) { return pick(time + " left", time + " مانده"); }

    static String tabAll() { return pick("All", "همه"); }
    static String tabDownloaded() { return pick("Downloaded", "دانلودشده"); }
    static String tabQueue() { return pick("Queue", "صف"); }
    static String typeFilter(String value) { return pick("Type: ", "نوع: ") + value; }
    static String chatFilter(String value) { return pick("Chat: ", "چت: ") + value; }
    static String type(FileType type) {
        switch (type) {
            case VIDEO: return pick("Videos", "فیلم");
            case IMAGE: return pick("Images", "عکس");
            case MUSIC: return pick("Music", "موزیک");
            case FILE: return pick("Files", "فایل");
            default: return tabAll();
        }
    }
    static String nothingHere() { return pick("Nothing matches this tab and filter.", "در این تب و فیلتر چیزی نیست."); }
    static String openFolder() { return pick("Open folder", "باز کردن پوشه"); }
    static String notInFolder() { return pick("The file could not be copied to Download/Telegram.", "فایل در پوشهٔ تلگرامِ دانلودها کپی نشد."); }

    static String reason(DownloadRules.Reason reason) {
        switch (reason) {
            case ONE_TIME: return pick("One-time media can't be saved.", "محتوای یک‌بارمصرف قابل ذخیره نیست.");
            case PROTECTED_CHAT: return pick("Saving is restricted in this chat.", "ذخیرهٔ محتوا در این چت بسته است.");
            case PROTECTED_MESSAGE: return pick("This message can't be saved.", "این پیام قابل ذخیره نیست.");
            case PAID: return pick("Paid media can't be saved.", "محتوای پولی قابل ذخیره نیست.");
            default: return "";
        }
    }
}
