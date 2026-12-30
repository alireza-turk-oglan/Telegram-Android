package org.alireza.tools;

import android.view.View;

import org.alireza.downloads.DownloadManagerActivity;
import org.telegram.messenger.R;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;

/** "Tg Tools" in the settings: the one list of everything that this app adds to Telegram. A new tool is a new row. */
public class TgToolsActivity extends UniversalFragment {

    public static final String TITLE = "Tg Tools";

    private static final int ID_DOWNLOADS = 1;
    private static final int ID_NUMERIC_ID = 2;
    private static final int ID_MUTUAL_CONTACTS = 3;

    /** What the settings row says under the title. */
    public static CharSequence settingsInfo() {
        return DownloadManagerActivity.settingsTitle();
    }

    @Override
    protected CharSequence getTitle() {
        return TITLE;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(SettingsActivity.SettingCell.Factory.of(ID_DOWNLOADS, IconBackgroundColors.GREEN.top, IconBackgroundColors.GREEN.bottom,
            R.drawable.msg_download, DownloadManagerActivity.settingsTitle(), DownloadManagerActivity.settingsInfo()));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(Texts.pick("Profiles and contacts", "پروفایل و مخاطبین")));
        items.add(UItem.asCheck(ID_NUMERIC_ID, Texts.pick("Show numeric ID", "نمایش آیدی عددی")).setChecked(ToolSettings.NUMERIC_ID.isOn()));
        items.add(UItem.asCheck(ID_MUTUAL_CONTACTS, Texts.pick("Mark mutual contacts", "علامت مخاطب دوطرفه")).setChecked(ToolSettings.MUTUAL_CONTACTS.isOn()));
        items.add(UItem.asShadow(Texts.pick(
            "The ID is in profiles, in the form that the Bot API uses. Tap it to copy. The sign with two arrows is for contacts who have you in their contacts too.",
            "آیدی در پروفایل‌ها و به شکلی است که Bot API استفاده می‌کند. برای کپی، رویش بزن. علامت دو فلش برای مخاطبی است که تو هم در مخاطبینش هستی.")));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_DOWNLOADS) {
            presentFragment(new DownloadManagerActivity());
        } else if (item.id == ID_NUMERIC_ID) {
            ToolSettings.NUMERIC_ID.toggle();
            listView.adapter.update(true);
        } else if (item.id == ID_MUTUAL_CONTACTS) {
            ToolSettings.MUTUAL_CONTACTS.toggle();
            listView.adapter.update(true);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
