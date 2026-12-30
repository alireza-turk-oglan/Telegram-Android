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
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_DOWNLOADS) {
            presentFragment(new DownloadManagerActivity());
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
