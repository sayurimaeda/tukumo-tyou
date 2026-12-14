package com.example.tukumo_tyou;

import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartException;

/** Never expose database messages, SQL or credentials in failure responses. */
@ControllerAdvice
public class StorageFailureAdvice {
    @ExceptionHandler(DataAccessException.class)
    @ResponseBody
    public ResponseEntity<String> storageUnavailable(DataAccessException failure){
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType("text/plain;charset=UTF-8"))
            .body("データの読み込み・保存を確認できませんでした。入力内容を控え、接続が戻ってから最新の一覧を確認してください。登録・取込・復元を再実行する前に、重複がないか確認してください。");
    }
    @ExceptionHandler(MultipartException.class)
    @ResponseBody
    public ResponseEntity<String> uploadRejected(MultipartException failure){
        return ResponseEntity.status(413).cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType("text/plain;charset=UTF-8"))
            .body("ファイルを受け付けられませんでした。1MB以下のCSVまたはJSONを選び直してください。取込完了ではありません。");
    }
}
