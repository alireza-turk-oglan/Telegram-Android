package org.alireza.downloads;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;

/** The tabs and the two filters above the download list. Holds what is chosen and says which files fit it. */
final class DownloadFilterBar extends LinearLayout {

    static final int TAB_ALL = 0;
    static final int TAB_DOWNLOADED = 1;
    static final int TAB_QUEUE = 2;
    static final int HEIGHT_DP = 88;

    int tab = TAB_ALL;
    FileType type = FileType.ALL;
    /** 0 means every chat. */
    long chat;

    private final Runnable onChanged;
    private final TextView[] tabs = new TextView[3];
    private final View[] lines = new View[3];
    private final TextView typeView;
    private final TextView chatView;

    DownloadFilterBar(Context context, Runnable onChanged, Utilities.Callback<View> chooseType, Utilities.Callback<View> chooseChat) {
        super(context);
        this.onChanged = onChanged;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        ThemeBind.backgroundColor(this, Theme.key_windowBackgroundWhite);

        final LinearLayout tabRow = new LinearLayout(context);
        final String[] titles = {DownloadTexts.tabAll(), DownloadTexts.tabDownloaded(), DownloadTexts.tabQueue()};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            final FrameLayout holder = new FrameLayout(context);
            holder.setOnClickListener(v -> {
                tab = index;
                showTab();
                onChanged.run();
            });
            tabs[i] = new TextView(context);
            tabs[i].setText(titles[i]);
            tabs[i].setTextSize(14);
            tabs[i].setTypeface(AndroidUtilities.bold());
            tabs[i].setGravity(Gravity.CENTER);
            holder.addView(tabs[i], LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            lines[i] = new View(context);
            lines[i].setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(2), Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4)));
            holder.addView(lines[i], LayoutHelper.createFrame(28, 3, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            tabRow.addView(holder, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
        }
        addView(tabRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46));

        final LinearLayout filterRow = new LinearLayout(context);
        typeView = filter(context, chooseType);
        chatView = filter(context, chooseChat);
        filterRow.addView(typeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
        filterRow.addView(new View(context), LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
        filterRow.addView(chatView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
        addView(filterRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, HEIGHT_DP - 46));

        showTab();
        typeView.setText(DownloadTexts.typeFilter(DownloadTexts.type(type)));
        chatView.setText(DownloadTexts.chatFilter(DownloadTexts.tabAll()));
    }

    private static TextView filter(Context context, Utilities.Callback<View> choose) {
        final TextView view = new TextView(context);
        view.setTextSize(14);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setMaxWidth(AndroidUtilities.dp(190));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(AndroidUtilities.dp(18), 0, AndroidUtilities.dp(18), 0);
        ThemeBind.textColor(view, Theme.key_windowBackgroundWhiteBlueText4);
        view.setOnClickListener(choose::run);
        return view;
    }

    private void showTab() {
        for (int i = 0; i < tabs.length; i++) {
            ThemeBind.textColor(tabs[i], i == tab ? Theme.key_windowBackgroundWhiteBlueText4 : Theme.key_windowBackgroundWhiteGrayText2);
            tabs[i].setSelected(i == tab);
            lines[i].setVisibility(i == tab ? VISIBLE : INVISIBLE);
        }
    }

    void setType(FileType value) {
        type = value;
        typeView.setText(DownloadTexts.typeFilter(DownloadTexts.type(value)));
        onChanged.run();
    }

    void setChat(long id, String name) {
        chat = id;
        chatView.setText(DownloadTexts.chatFilter(id == 0 ? DownloadTexts.tabAll() : name));
        onChanged.run();
    }

    boolean accepts(MessageObject message) {
        return (chat == 0 || message.getDialogId() == chat) && (type == FileType.ALL || FileType.of(message) == type);
    }
}
