package com.example.tukumo_tyou;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

/** Synthetic owners are rolled back; refuse every database except the isolated verification endpoint. */
@SpringBootTest(properties={"debug=false","logging.level.root=WARN","logging.level.com.example=WARN","logging.level.org.springframework.jdbc=WARN"})
class BusinessLoadTest extends ScopedRegressionTest {
    @Autowired TodoService todos;@Autowired OperationJournal history;@Autowired DataTransferService transfer;@Autowired RepeatService repeats;
    @Autowired javax.sql.DataSource source;
    static final Path REPORT=Path.of("target/business-load.csv");
    <T> T measure(int count,String operation,Supplier<T> action)throws Exception {
        long heapBefore=used(),readsBefore=reads(),start=System.nanoTime();
        T value=action.get();long elapsed=System.nanoTime()-start,delta=used()-heapBefore,reads=reads()-readsBefore;
        String row=count+","+operation+","+String.format(Locale.ROOT,"%.3f",elapsed/1e6)+","+delta+","+reads+","+(value instanceof Collection<?> c?c.size():value instanceof byte[] b?b.length:value)+"\n";
        Files.writeString(REPORT,row,StandardOpenOption.CREATE,StandardOpenOption.APPEND);return value;
    }
    long used(){return Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();}
    long reads(){return accountFixtures.queryForList("SHOW SESSION STATUS WHERE Variable_name IN ('Handler_read_key','Handler_read_next','Handler_read_rnd_next')").stream().mapToLong(r->Long.parseLong(r.get("Value").toString())).sum();}
    @ParameterizedTest @ValueSource(ints={100,1000,10000})
    void syntheticWorkload(int count)throws Exception {
        try(var c=source.getConnection()){assertTrue(c.getMetaData().getURL().startsWith("jdbc:mysql://127.0.0.1:33383/tukumo_stage3_verify"));}
        LocalDate day=LocalDate.of(2028,2,1);long owner=AccountScope.id();
        var rows=new ArrayList<Object[]>();for(int i=0;i<count;i++)rows.add(new Object[]{owner,"synthetic-"+i,day.plusDays(i%29),day.plusDays(i%29),"NOT_STARTED"});
        measure(count,"insert",()->{accountFixtures.batchUpdate("INSERT INTO todos(owner_id,task_name,scheduled_date,due_date,is_daily,progress_status) VALUES (?,?,?,?,false,?)",rows);return count;});
        var page=measure(count,"page-search-sort",()->todos.searchPage("synthetic","desc","INCOMPLETE",day,1).todos());assertEquals(10,page.size());
        assertEquals(count,measure(count,"count",()->todos.countForBackup()));
        measure(count,"pin",()->{todos.setPinned(page.getFirst().getTodoId(),true);return 1;});
        measure(count,"calendar-week",()->todos.search("","asc",day,day.plusDays(6)));
        measure(count,"calendar-month",()->todos.search("","asc",day,day.plusMonths(1).minusDays(1)));
        measure(count,"progress",()->todos.search("","asc").stream().filter(t->"COMPLETED".equals(t.getProgressStatus())).count());
        measure(count,"history",()->history.recent());
        measure(count,"csv-export-rows",()->todos.searchForExport(TodoService.ListQuery.from("","asc","INCOMPLETE",AppSettings.DEFAULTS)));
        measure(count,"csv-import-preview",()->transfer.csv("お務め名,期限,頻度,詳細メモ\nsample,2028-02-29,通常,\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)).data().tasks());
        if(count<=1000){byte[] bytes=measure(count,"backup-export-bytes",()->transfer.exportBackup());measure(count,"backup-restore-preview",()->transfer.restore(bytes).data().tasks());}
        else measure(count,"backup-over-limit-rejected",()->{assertThrows(IllegalArgumentException.class,()->transfer.exportBackup());return 0;});
        var rule=new RepeatService.Rule(0,"repeat-load","","WEEK",127,1,day,null,true,false,"SKIP",0);
        measure(count,"repeat-date-calculation",()->RepeatService.dates(rule,day,day.plusDays(29),AppSettings.DEFAULTS,Set.of()));
    }
}
