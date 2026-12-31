package org.alireza.tools;

import android.view.View;

import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** "Tg Setting" in the settings: the switches of what this app adds to Telegram. The download manager has its own row there. */
public class TgToolsActivity extends UniversalFragment {

    public static final String TITLE = "Tg Setting";

    private static final int ID_NUMERIC_ID = 2;
    private static final int ID_MUTUAL_CONTACTS = 3;
    private static final int ID_MESSAGE_SHOT = 4;
    private static final int ID_SHAMSI_DATES = 5;
    private static final int ID_FORWARD_COUNT = 6;

    /** What the settings row says under the title. */
    public static CharSequence settingsInfo() {
        return Texts.pick("Numeric ID, mutual contacts, Shot, forward count and Shamsi dates", "آیدی عددی، مخاطب دوطرفه، اسکرین شات از پیام، تعداد فروارد و تاریخ شمسی");
    }

    @Override
    protected CharSequence getTitle() {
        return TITLE;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asHeader(Texts.pick("Profiles and contacts", "پروفایل و مخاطبین")));
        items.add(UItem.asCheck(ID_NUMERIC_ID, Texts.pick("Show numeric ID", "نمایش آیدی عددی")).setChecked(ToolSettings.NUMERIC_ID.isOn()));
        items.add(UItem.asCheck(ID_MUTUAL_CONTACTS, Texts.pick("Mark mutual contacts", "علامت مخاطب دوطرفه")).setChecked(ToolSettings.MUTUAL_CONTACTS.isOn()));
        items.add(UItem.asShadow(Texts.pick(
            "The ID is in profiles, in the form that the Bot API uses. Tap it to copy. The sign with two arrows is for contacts who have you in their contacts too.",
            "آیدی در پروفایل‌ها و به شکلی است که Bot API استفاده می‌کند. برای کپی، رویش بزن. علامت دو فلش برای مخاطبی است که تو هم در مخاطبینش هستی.")));
        items.add(UItem.asHeader(Texts.pick("Messages", "پیام‌ها")));
        items.add(UItem.asCheck(ID_MESSAGE_SHOT, Texts.pick("Shot", "اسکرین شات از پیام")).setChecked(ToolSettings.MESSAGE_SHOT.isOn()));
        items.add(UItem.asShadow(Texts.pick(
            "Turns one message or several selected ones into a 4K image, from the message menu or the bar of selected messages.",
            "از یک پیام یا چند پیام انتخاب‌شده یک عکس 4K می‌سازد؛ از منوی پیام یا نوار پیام‌های انتخاب‌شده.")));
        items.add(UItem.asCheck(ID_FORWARD_COUNT, Texts.pick("Forward count in channels", "تعداد فروارد در چنل‌ها")).setChecked(ToolSettings.FORWARD_COUNT.isOn()));
        items.add(UItem.asShadow(Texts.pick(
            "How many times a channel post was forwarded, next to its views.",
            "تعداد فروارد هر پست چنل، کنار تعداد بازدید آن.")));
        items.add(UItem.asHeader(Texts.pick("Dates", "تاریخ")));
        items.add(UItem.asCheck(ID_SHAMSI_DATES, Texts.pick("Shamsi dates", "تاریخ شمسی")).setChecked(ToolSettings.SHAMSI_DATES.isOn()));
        items.add(UItem.asShadow(Texts.pick(
            "Dates in chats, the calendar, search and date pickers are in the Persian calendar.",
            "تاریخ چت‌ها، تقویم، جستجو و انتخاب تاریخ شمسی نشان داده می‌شود.")));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_NUMERIC_ID) {
            ToolSettings.NUMERIC_ID.toggle();
            listView.adapter.update(true);
        } else if (item.id == ID_MUTUAL_CONTACTS) {
            ToolSettings.MUTUAL_CONTACTS.toggle();
            listView.adapter.update(true);
        } else if (item.id == ID_MESSAGE_SHOT) {
            ToolSettings.MESSAGE_SHOT.toggle();
            listView.adapter.update(true);
        } else if (item.id == ID_SHAMSI_DATES) {
            ToolSettings.SHAMSI_DATES.toggle();
            listView.adapter.update(true);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        } else if (item.id == ID_FORWARD_COUNT) {
            ToolSettings.FORWARD_COUNT.toggle();
            listView.adapter.update(true);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
