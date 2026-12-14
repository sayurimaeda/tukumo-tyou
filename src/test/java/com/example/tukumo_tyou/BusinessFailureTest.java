package com.example.tukumo_tyou;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.example.tukumo_tyou.api.HolidayClient;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BusinessFailureTest {
    @Test void holidayFailureDoesNotInventWorkingDaysOrWrite(){
        var todos=mock(TodoService.class);var settings=mock(AppSettingsService.class);var bulk=mock(BulkTodoService.class);var holidays=mock(HolidayClient.class);
        when(settings.load()).thenReturn(new AppSettingsService.Loaded(new AppSettings("THREE_STEP","SIMPLE","LIGHT",null,null,null,127,true),true,ButtonStyle.HITODAMA,true,null));
        when(todos.search("","asc")).thenReturn(List.of());when(holidays.getHolidays(any(),any())).thenThrow(new IllegalStateException("offline"));
        var voice=new VoiceQueryService(todos,settings,bulk,holidays);
        assertThrows(IllegalArgumentException.class,()->voice.preview("登録済みのお務めのない勤務日"));verifyNoInteractions(bulk);
    }
    @Test void unavailableSettingsDoNotFallBackToAConfidentVoiceAnswer(){
        var todos=mock(TodoService.class);var settings=mock(AppSettingsService.class);var bulk=mock(BulkTodoService.class);
        when(settings.load()).thenReturn(new AppSettingsService.Loaded(AppSettings.DEFAULTS,false,ButtonStyle.HITODAMA,false,null));
        assertThrows(IllegalArgumentException.class,()->new VoiceQueryService(todos,settings,bulk,mock(HolidayClient.class)).preview("明日のお務め"));verifyNoInteractions(todos,bulk);
    }
}
