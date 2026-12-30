package org.alireza.downloads;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DownloadRulesTest {

    private static DownloadRules.Reason check(boolean oneTime, boolean chat, boolean message, boolean paid) {
        final DownloadRules.Content content = new DownloadRules.Content();
        content.oneTime = oneTime;
        content.protectedChat = chat;
        content.protectedMessage = message;
        content.paid = paid;
        return DownloadRules.check(content);
    }

    @Test
    public void everyRestrictionBlocks() {
        assertEquals(DownloadRules.Reason.ALLOWED, check(false, false, false, false));
        assertEquals(DownloadRules.Reason.ONE_TIME, check(true, false, false, false));
        assertEquals(DownloadRules.Reason.PROTECTED_CHAT, check(false, true, false, false));
        assertEquals(DownloadRules.Reason.PROTECTED_MESSAGE, check(false, false, true, false));
        assertEquals(DownloadRules.Reason.PAID, check(false, false, false, true));
        assertEquals(DownloadRules.Reason.ONE_TIME, check(true, true, true, true));
    }
}
