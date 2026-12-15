package com.example.tukumo_tyou;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"debug=false","logging.level.root=WARN","logging.level.com.example=WARN","logging.level.org.springframework.jdbc=WARN"})
class BusinessConcurrencyTest {
    @Autowired JdbcTemplate jdbc;@Autowired TodoService todos;@Autowired DataTransferService transfer;
    @Autowired RepeatService repeats;@Autowired AppSettingsService settings;@Autowired PlatformTransactionManager transactions;
    long owner;String username;
    void login(){SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(new AccountScope.Principal(owner,username,"",true,0),null,List.of()));}
    @BeforeEach void fixture()throws Exception {
        try(var c=jdbc.getDataSource().getConnection()){assertTrue(c.getMetaData().getURL().startsWith("jdbc:mysql://127.0.0.1:33383/tukumo_stage3_verify"));}
        username="concurrency-"+UUID.randomUUID().toString().substring(0,18);
        jdbc.update("INSERT INTO app_users(username,display_name,password_hash) VALUES (?,'QA','!')",username);
        owner=jdbc.queryForObject("SELECT user_id FROM app_users WHERE username=?",Long.class,username);
        jdbc.update("INSERT INTO app_settings(owner_id) VALUES (?)",owner);login();
    }
    @AfterEach void cleanup(){
        try{if(owner>0)new TransactionTemplate(transactions).executeWithoutResult(s->{
            jdbc.update("DELETE FROM todo_repeat_rule WHERE owner_id=?",owner);
            jdbc.update("DELETE FROM todos WHERE owner_id=?",owner);
            jdbc.update("DELETE FROM app_settings WHERE owner_id=?",owner);
            jdbc.update("DELETE FROM app_users WHERE user_id=?",owner);
        });}finally{SecurityContextHolder.clearContext();}
    }
    Todo task(){Todo t=new Todo();t.setTaskName("concurrent");t.setDaily(false);t.setProgressStatus("NOT_STARTED");todos.create(t);return todos.findById(t.getTodoId());}
    List<Object> race(Supplier<?> a,Supplier<?> b)throws Exception {
        var ready=new CountDownLatch(2);var start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            var futures=new ArrayList<Future<Object>>();
            for(Supplier<?> action:List.of(a,b))futures.add(pool.submit(()->{login();ready.countDown();assertTrue(start.await(5,TimeUnit.SECONDS));try{return action.get();}catch(RuntimeException ex){return ex;}finally{SecurityContextHolder.clearContext();}}));
            assertTrue(ready.await(5,TimeUnit.SECONDS));start.countDown();
            return List.of(futures.get(0).get(20,TimeUnit.SECONDS),futures.get(1).get(20,TimeUnit.SECONDS));
        }
    }
    @Test void twoEditorsOnlyOneWins()throws Exception {
        Todo t=task();String revision=t.editToken();
        var results=race(()->todos.updateProgress(t.getTodoId(),"COMPLETED",revision),()->todos.updateProgress(t.getTodoId(),"IN_PROGRESS",revision));
        assertEquals(1,results.stream().filter(v->Integer.valueOf(1).equals(v)).count());
        assertEquals(1,results.stream().filter(v->Integer.valueOf(TodoService.STALE).equals(v)).count());
    }
    @Test void concurrentRestoreHasOneReceiptAndOneAddition()throws Exception {
        task();var plan=transfer.restore(transfer.exportBackup());
        var results=race(()->transfer.apply(plan,false,true),()->transfer.apply(plan,false,true));
        assertEquals(1,results.stream().filter(v->v instanceof DataTransferService.Result).count());
        assertEquals(1,results.stream().filter(v->v instanceof IllegalArgumentException).count());assertEquals(2,todos.countForBackup());
    }
    @Test void simultaneousRepeatGenerationDoesNotDuplicate()throws Exception {
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Tokyo"));
        long id=repeats.create(new RepeatService.Rule(0,"concurrent-rule","","WEEK",127,1,today,today.plusDays(2),true,false,"SKIP",0));
        var plan=repeats.preview(id);var results=race(()->{repeats.apply(plan);return true;},()->{repeats.apply(plan);return true;});
        assertEquals(List.of(true,true),results);assertEquals(3,todos.countForBackup());
    }
    @Test void settingsRevisionAllowsOnlyOneConcurrentChange()throws Exception {
        String revision=settings.sharedView(settings.load()).revision();LocalDate day=LocalDate.of(2027,1,1);
        var results=race(()->{settings.setDayOverride(day,"OFF",revision);return true;},()->{settings.setDayOverride(day,"WORK",revision);return true;});
        assertEquals(1,results.stream().filter(Boolean.TRUE::equals).count());assertEquals(1,results.stream().filter(v->v instanceof IllegalArgumentException).count());
    }
    @Test void failedV4RestoreAlsoRollsBackNewGenreAndSiteMapping(){
        task();
        var source=transfer.restore(transfer.exportBackup()).data();
        String id=java.util.UUID.randomUUID().toString();
        var broken=new ConstructionWorkspace.Data(List.of(),java.util.Map.of("9999999","missing"),
                java.util.Map.of(),java.util.Map.of());
        var data=new DataTransferService.Backup(4,source.tasks(),List.of(),null,null,null,List.of(),broken,
                List.of(new GenreService.Genre(id,"失敗検証",null)));
        var plan=new DataTransferService.ImportPlan(owner,data,null,false,"1".repeat(64),List.of(),false);
        assertThrows(IllegalArgumentException.class,()->transfer.apply(plan,false,true));
        assertEquals(1,todos.countForBackup());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM user_genres WHERE owner_id=?",Integer.class,owner));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM account_restore_receipt WHERE owner_id=?",Integer.class,owner));
    }
    @Test void midwayRestoreFailureRollsBackRowsHistoryAndReceipt(){
        task();var real=transfer.restore(transfer.exportBackup());var good=real.data().tasks().getFirst();
        var invalid=new DataTransferService.Task(null,null,null,null,false,"NOT_STARTED",null,false,null,null,null,null);
        var data=new DataTransferService.Backup(3,List.of(good,invalid),List.of(),null,null,null,List.of());
        var bad=new DataTransferService.ImportPlan(owner,data,null,false,"0".repeat(64),List.of(),false);
        long history=jdbc.queryForObject("SELECT COUNT(*) FROM todo_operation_history WHERE owner_id=?",Long.class,owner);
        assertThrows(RuntimeException.class,()->transfer.apply(bad,false,true));assertEquals(1,todos.countForBackup());
        assertEquals(history,jdbc.queryForObject("SELECT COUNT(*) FROM todo_operation_history WHERE owner_id=?",Long.class,owner));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM account_restore_receipt WHERE owner_id=?",Integer.class,owner));
    }
}
