package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class VoiceProgressPolicyTest {
    @Test void voiceProgressUsesExactlyTheStatesAvailableToNormalControls() {
        var two = new AppSettings("TWO_STEP", "SIMPLE", "LIGHT", null, null, null, 127);
        var three = new AppSettings("THREE_STEP", "SIMPLE", "LIGHT", null, null, null, 127);

        assertEquals("NOT_COMPLETED", VoiceQueryService.progressAction("未完了", two));
        assertEquals("NOT_COMPLETED", VoiceQueryService.progressAction("未着手", two));
        assertEquals("COMPLETED", VoiceQueryService.progressAction("完了", two));
        assertNull(VoiceQueryService.progressAction("進行中", two));

        assertEquals("NOT_STARTED", VoiceQueryService.progressAction("未着手", three));
        assertEquals("IN_PROGRESS", VoiceQueryService.progressAction("進行中", three));
        assertEquals("COMPLETED", VoiceQueryService.progressAction("完了", three));
        assertNull(VoiceQueryService.progressAction("未完了", three));
    }
}
