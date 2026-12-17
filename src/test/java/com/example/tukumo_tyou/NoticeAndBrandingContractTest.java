package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class NoticeAndBrandingContractTest {
    private static final String BRANDING = "本サイトは職業訓練の学習課題として制作した架空のWebアプリです。";

    @Test
    void everyRenderedPageUsesTheSharedEducationalNoticeAtTopAndFooter() throws Exception {
        Path templates = Path.of("src/main/resources/templates");
        List<Path> pages;
        try (var files = Files.list(templates)) {
            pages = files.filter(path -> path.toString().endsWith(".html"))
                    .filter(path -> !List.of("settings-menu.html", "form-feedback.html", "repeat-fields.html")
                            .contains(path.getFileName().toString()))
                    .filter(path -> {
                        try { return Files.readString(path).contains("<body"); }
                        catch (Exception e) { throw new java.io.UncheckedIOException(new java.io.IOException(e)); }
                    }).toList();
        }
        assertFalse(pages.isEmpty());
        for (Path page : pages) {
            String html = Files.readString(page);
            assertTrue(html.contains("fragments/learning-notice :: header"), page + " is missing the top notice");
            assertTrue(html.contains("fragments/learning-notice :: footer"), page + " is missing the footer notice");
        }
        String fragment = Files.readString(templates.resolve("fragments/learning-notice.html"));
        assertEquals(2, count(fragment, BRANDING));
        assertTrue(fragment.contains("個人情報は入力しないでください。"));
        assertTrue(Files.readString(templates.resolve("register.html")).contains("fragments/learning-notice :: privacy"));
        assertTrue(Files.readString(templates.resolve("settings.html")).contains("fragments/learning-notice :: privacy"));
        String registration = Files.readString(templates.resolve("register.html"));
        String settings = Files.readString(templates.resolve("settings.html"));
        assertTrue(registration.contains("架空のID") && registration.contains("数字だけのID（例 00123）"));
        assertTrue(registration.contains("架空の会社名や部署名") && registration.contains("実際の氏名は使わず、ニックネーム"));
        assertTrue(settings.contains("架空の会社名や部署名") && settings.contains("ニックネームを60文字以内"));
        String home = Files.readString(templates.resolve("index.html"));
        assertTrue(home.contains("予定と期限の確認") && home.contains("空き時間候補"));
        assertTrue(home.contains("確認ボタンを押してから実行します") && home.contains("保存しません"));
        assertFalse(home.contains("正式採用前の試作"));
        String css = Files.readString(Path.of("src/main/resources/static/css/style.css"));
        assertTrue(css.contains(".learning-notice") && css.contains("var(--ink)")
                && css.contains("body[data-display=\"YOKAI\"]") && css.contains("overflow-wrap: anywhere"));
    }

    @Test
    void noticeDeliveryFetchesBeforeMarkingSentAndUsesBoundedAccountScopedCrossTabClaims() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/notices.js"));
        int fetch = js.indexOf("async function sendDailyNotice(kind, today)");
        int taskFetch = js.indexOf("await fetch(\"/api/todos\")", fetch);
        int publish = js.indexOf("publishMessage(content)", fetch);
        int markSent = js.indexOf("await completeDelivery(key, true)");
        assertTrue(fetch >= 0 && taskFetch > fetch && publish > taskFetch && markSent > publish,
                "notice contents must be retrieved and displayed before recording successful delivery");
        assertTrue(js.contains("indexedDB.open(DELIVERY_DB, 1)"));
        assertTrue(js.contains("db.transaction(\"deliveries\", \"readwrite\")"));
        assertTrue(js.contains("navigator.locks?.request) await navigator.locks.request(key, deliver)"));
        assertTrue(js.contains("SharedState.storageKey(`tsukumo-notice-${now.date}-${kind}`)"));
        assertTrue(js.contains("MAX_NOTICE_ATTEMPTS") && js.contains("RETRY_DELAYS_MS = [60_000, 300_000, 900_000]"));
        assertTrue(js.contains("async function retryIsDue(key)") && js.contains("!dueRetries.size")
                && js.contains("const retryDue = dueRetries.has(kind)"),
                "due retries must be polled after the original scheduled minute has passed");
        assertTrue(js.contains("${now.date}-${kind}"), "morning/evening and Tokyo-date keys must stay independent");
        assertTrue(js.contains("Notification.permission === \"granted\"") && js.contains("publishMessage(content)"),
                "in-page notices must render without browser notification permission");
        assertTrue(js.contains("複数画面でのお触れ重複を防ぐ保存領域を利用できないため、今回は通知を保留しました。"),
                "delivery must fail closed if cross-tab coordination storage is unavailable");
    }

    private static int count(String value, String needle) {
        int total = 0, offset = 0;
        while ((offset = value.indexOf(needle, offset)) >= 0) { total++; offset += needle.length(); }
        return total;
    }
}
