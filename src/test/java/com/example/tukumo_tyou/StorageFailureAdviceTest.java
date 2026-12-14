package com.example.tukumo_tyou;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class StorageFailureAdviceTest {
    @RestController static class Faults {
        @PostMapping("/storage-fault") String database(){throw new DataAccessResourceFailureException("internal-private-connection");}
        @PostMapping("/upload-fault") String upload(){throw new MaxUploadSizeExceededException(1048576);}
    }
    @Test void storageFailureIsNotSuccessAndLeaksNoConnectionDetails()throws Exception {
        MockMvcBuilders.standaloneSetup(new Faults()).setControllerAdvice(new StorageFailureAdvice()).build()
            .perform(post("/storage-fault")).andExpect(status().isServiceUnavailable())
            .andExpect(header().string("Cache-Control","no-store"))
            .andExpect(content().string(containsString("再実行する前に")))
            .andExpect(content().string(not(containsString("internal-private"))));
    }
    @Test void frameworkUploadLimitHasClearFailureResponse()throws Exception {
        MockMvcBuilders.standaloneSetup(new Faults()).setControllerAdvice(new StorageFailureAdvice()).build()
            .perform(post("/upload-fault")).andExpect(status().is(413))
            .andExpect(content().string(containsString("取込完了ではありません")));
    }
}
