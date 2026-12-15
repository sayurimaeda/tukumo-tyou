package com.example.tukumo_tyou;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest @AutoConfigureMockMvc(addFilters=false)
class ConstructionWorkspaceTest extends ScopedRegressionTest {
 @Autowired ConstructionWorkspace work;@Autowired TodoService todos;@Autowired MockMvc mvc;@Autowired DataTransferService transfer;
 void site(long rev,String id,String name,boolean archived){work.change(rev,"site",id,name,"Tokyo","memo",archived,null,null,null,null);}
 @Test void siteLifecycleAndStaleRevisionPreserveTasks(){site(0,null,"A",false);var s=work.load();String id=s.data().sites().getFirst().id();assertThrows(IllegalArgumentException.class,()->site(0,id,"stale",true));
 Todo t=new Todo();t.setTaskName("task");t.setDaily(false);t.setProgressStatus("NOT_STARTED");todos.create(t);
 work.change(1,"assign",id,null,null,null,false,t.getTodoId().toString(),null,null,null);assertEquals(1,work.tasks(work.load().data(),id).size());
 site(2,id,"A",true);assertNotNull(todos.findById(t.getTodoId()));assertEquals(1,work.tasks(work.load().data(),id).size());}
 @Test void gapCalculationClipsCrossMidnightAndBreaks(){LocalDate d=LocalDate.of(2028,2,29);var slots=ConstructionWorkspace.gaps(d.atTime(8,0),d.atTime(17,0),List.of(new ConstructionWorkspace.Slot(d.minusDays(1).atTime(23,0),d.atTime(9,0)),new ConstructionWorkspace.Slot(d.atTime(12,0),d.atTime(13,0)),new ConstructionWorkspace.Slot(d.atTime(16,0),d.plusDays(1).atTime(1,0))),60);assertEquals(List.of(new ConstructionWorkspace.Slot(d.atTime(9,0),d.atTime(12,0)),new ConstructionWorkspace.Slot(d.atTime(13,0),d.atTime(16,0))),slots);}
 @Test void invalidHoursAndUnknownForeignSiteAreRejected(){assertThrows(IllegalArgumentException.class,()->new ConstructionWorkspace.Hours(LocalTime.NOON,LocalTime.of(8,0),null,null).validate());
 assertThrows(IllegalArgumentException.class,()->site(0,"foreign-id","no",false));assertTrue(work.load().data().sites().isEmpty());assertThrows(IllegalArgumentException.class,()->work.free(LocalDate.of(2028,2,29),30));}
 @Test void dateHoursOverrideWeekdayAndDefault(){var a=new ConstructionWorkspace.Hours(LocalTime.of(8,0),LocalTime.of(17,0),null,null);var b=new ConstructionWorkspace.Hours(LocalTime.of(9,0),LocalTime.of(16,0),null,null);LocalDate d=LocalDate.of(2028,2,29);var data=new ConstructionWorkspace.Data(List.of(),Map.of(),Map.of("DEFAULT",a,d.toString(),b),Map.of());assertEquals(b,ConstructionWorkspace.hours(data,d));assertEquals(a,ConstructionWorkspace.hours(data,d.plusDays(1)));}
 @Test void existingScreensRenderAndReferenceExportHasNoCredentials()throws Exception{site(0,null,"<site>",false);for(String path:List.of("/settings","/todos","/calendar","/progress"))mvc.perform(get(path)).andExpect(status().isOk());String data=new String(work.export(),java.nio.charset.StandardCharsets.UTF_8);assertFalse(data.contains("password"));assertFalse(data.contains("owner_id"));}
 @Test void integratedBackupRestoresSiteAssignmentWithNewTaskAndSiteIds(){site(0,null,"backup-site",false);var siteId=work.load().data().sites().getFirst().id();Todo t=new Todo();t.setTaskName("assigned-backup-task");t.setDaily(false);t.setProgressStatus("NOT_STARTED");todos.create(t);work.change(1,"assign",siteId,null,null,null,false,t.getTodoId().toString(),null,null,null);var plan=transfer.restore(transfer.exportBackup());assertEquals(4,plan.data().version());transfer.apply(plan,false,true);var assignments=work.load().data().assignments();assertEquals(2,assignments.values().stream().filter(id->work.load().data().sites().stream().anyMatch(s->s.id().equals(id)&&s.name().equals("backup-site"))).count());}
}
