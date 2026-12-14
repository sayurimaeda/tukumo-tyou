package com.example.tukumo_tyou;

import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Bounded UTF-8 CSV reader. Quoted commas/newlines and escaped quotes follow RFC4180. */
public final class CsvImport {
    private CsvImport() {}
    public static List<Todo> parse(byte[] bytes) {
        if(bytes.length==0||bytes.length>1048576)throw new IllegalArgumentException("CSVは空でない1MB以下のUTF-8ファイルにしてください。");
        String text;
        try{text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
        catch(CharacterCodingException ex){throw new IllegalArgumentException("文字コードはUTF-8で保存してください。");}
        if(text.startsWith("\uFEFF"))text=text.substring(1);
        List<List<String>> rows=new ArrayList<>(); var row=new ArrayList<String>(); var field=new StringBuilder();
        boolean quoted=false,closed=false;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if(quoted){if(c=='"'){if(i+1<text.length()&&text.charAt(i+1)=='"'){field.append('"');i++;}else{quoted=false;closed=true;}}else field.append(c);}
            else if(c==','||c=='\r'||c=='\n'){
                row.add(field.toString());field.setLength(0);closed=false;
                if(c!=','){rows.add(List.copyOf(row));row.clear();if(c=='\r'&&i+1<text.length()&&text.charAt(i+1)=='\n')i++;}
            }else if(c=='"'&&field.isEmpty()&&!closed)quoted=true;
            else {if(closed||c=='"')throw new IllegalArgumentException("CSVの引用符が不正です。");field.append(c);}
            if(rows.size()>101 || row.size()>6 || field.length()>4000)throw new IllegalArgumentException("CSVは100件以内、各列の長さを確認してください。");
        }
        if(quoted)throw new IllegalArgumentException("CSVの引用符が閉じられていません。");
        if(!field.isEmpty()||!row.isEmpty()||closed){row.add(field.toString());rows.add(row);}
        if(rows.isEmpty())throw new IllegalArgumentException("見出し行が必要です。");
        boolean exported=rows.getFirst().equals(List.of("お務め名","期限・頻度","進捗状態","完了日時","印"));
        if(!exported&&!rows.getFirst().equals(List.of("お務め名","期限","頻度","詳細メモ")))throw new IllegalArgumentException("見出しは「お務め名,期限,頻度,詳細メモ」または既存書き出しの5列を使用してください。");
        var result=new ArrayList<Todo>(); var errors=new ArrayList<String>();
        for(int i=1;i<rows.size();i++) {
            var cells=rows.get(i);
            if(cells.size()==1&&cells.getFirst().isEmpty())continue;
            try {
                if(cells.size()!=(exported?5:4))throw new IllegalArgumentException("列数が違います。");
                Todo todo=new Todo();String name=cells.get(0).strip();
                if(name.isEmpty()||name.length()>255)throw new IllegalArgumentException("お務め名は1〜255文字です。");
                String memo=exported?null:cells.get(3);
                if(memo!=null&&memo.length()>2000)throw new IllegalArgumentException("メモは2000文字以内です。");
                for(String value:List.of(name,memo==null?"":memo)){String valueStart=value.stripLeading();if(!valueStart.isEmpty()&&"=+-@＝＋－＠".indexOf(valueStart.charAt(0))>=0)throw new IllegalArgumentException("式と誤認される先頭記号は使用できません。");}
                String due=cells.get(1).strip();boolean daily;
                if(exported){daily=due.equals("毎日");if(daily||due.equals("期限なし"))due="";else due=LocalDate.parse(due,DateTimeFormatter.ofPattern("uuuu年MM月dd日").withResolverStyle(java.time.format.ResolverStyle.STRICT)).toString();}
                else {String frequency=cells.get(2).strip();if(!List.of("毎日","通常","毎日ではない","").contains(frequency))throw new IllegalArgumentException("頻度は毎日または通常です。");daily=frequency.equals("毎日");}
                todo.setTaskName(name);todo.setDetailMemo(memo);todo.setDaily(daily);todo.setDueDate(due.isEmpty()?null:LocalDate.parse(due));result.add(todo);
            }catch(RuntimeException ex){errors.add((i+1)+"行目："+(ex instanceof java.time.DateTimeException?"日付は正しいYYYY-MM-DDを指定してください。":ex.getMessage()));}
        }
        if(!errors.isEmpty())throw new IllegalArgumentException(String.join("\n",errors));
        if(result.isEmpty()||result.size()>100)throw new IllegalArgumentException("登録対象は1〜100件です。");
        return List.copyOf(result);
    }
}
