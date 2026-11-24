package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class NoteTransfer {
    static final int IMPORT=401, EXPORT_JSON=402, EXPORT_CSV=403;
    private static final int MAX_FILE=8*1024*1024;

    private NoteTransfer() {}

    static int importNotes(InputStream stream,PersonalEntries database) throws Exception {
        String data=readAll(stream);
        String normalized=data.trim();
        if (normalized.startsWith("\uFEFF")) normalized=normalized.substring(1).trim();
        List<PersonalEntries.Note> imported=normalized.startsWith("[") || normalized.startsWith("{")
            ?fromJson(normalized):fromCsv(normalized);
        Set<List<String>> seen=new HashSet<>();
        for (PersonalEntries.Note note : database.all()) seen.add(fingerprint(note));
        imported.removeIf(note->!seen.add(fingerprint(note)));
        database.writeAll(imported);
        return imported.size();
    }

    private static List<String> fingerprint(PersonalEntries.Note note) {
        return java.util.Arrays.asList(note.title,note.keywords,note.body);
    }

    static String exportNotes(List<PersonalEntries.Note> notes,boolean csv) throws Exception {
        if (csv) {
            StringBuilder output=new StringBuilder("\uFEFFtitle,keywords,body\r\n");
            for (PersonalEntries.Note note : notes) {
                csvField(output,note.title).append(',');
                csvField(output,note.keywords).append(',');
                csvField(output,note.body).append("\r\n");
            }
            return output.toString();
        }
        JSONArray rows=new JSONArray();
        for (PersonalEntries.Note note : notes) rows.put(new JSONObject().put("title",note.title)
            .put("keywords",note.keywords).put("body",note.body));
        return new JSONObject().put("format",1).put("notes",rows).toString(2);
    }

    private static StringBuilder csvField(StringBuilder buffer,String field) {
        return buffer.append('"').append(field.replace("\"","\"\"")).append('"');
    }

    private static List<PersonalEntries.Note> fromJson(String data) throws Exception {
        JSONArray rows=data.startsWith("[")?new JSONArray(data):new JSONObject(data).getJSONArray("notes");
        List<PersonalEntries.Note> notes=new ArrayList<>();
        if(rows.length()>2000) throw new IOException("每次最多匯入 2,000 筆資料。");
        for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);
            add(notes,row.getString("title"),row.optString("keywords",row.optString("aliases","")),row.optString("body",""));
        }
        return notes;
    }

    private static List<PersonalEntries.Note> fromCsv(String data) throws IOException {
        List<List<String>> lines=csvRows(data);
        if(lines.isEmpty()) throw new IOException("CSV 缺少標題列。");
        List<String> header=lines.get(0);
        int title=column(header,"title","名稱");
        int aliases=column(header,"keywords","aliases","別名","關鍵字");
        int body=column(header,"body","內容");
        if(title<0) throw new IOException("CSV 需要 title 或「名稱」欄位。");
        if(lines.size()>2001) throw new IOException("每次最多匯入 2,000 筆資料。");
        List<PersonalEntries.Note> notes=new ArrayList<>();
        for(int i=1;i<lines.size();i++) {
            List<String> row=lines.get(i);
            if(row.size()==1 && row.get(0).trim().isEmpty()) continue;
            if(row.size()!=header.size()) throw new IOException("CSV 第 "+(i+1)+" 列的欄位數不符。");
            add(notes,row.get(title),aliases<0?"":row.get(aliases),body<0?"":row.get(body));
        }
        return notes;
    }

    private static int column(List<String> header,String... names) {
        for(int i=0;i<header.size();i++) {
            for(String name : names) if(name.equalsIgnoreCase(header.get(i).trim())) return i;
        }
        return -1;
    }

    private static void add(List<PersonalEntries.Note> notes,String title,String keywords,String body) throws IOException {
        title=title.trim();
        if(title.isEmpty() || title.length()>100 || keywords.length()>220 || body.length()>24000) {
            throw new IOException("有資料缺少名稱或超過欄位字數限制。");
        }
        notes.add(new PersonalEntries.Note(UUID.randomUUID().toString(),title,keywords,body,""));
    }

    static List<List<String>> csvRows(String data) throws IOException {
        List<List<String>> rows=new ArrayList<>();
        List<String> row=new ArrayList<>();
        StringBuilder field=new StringBuilder();
        boolean quoted=false,closed=false;
        for(int i=0;i<data.length();i++) {
            char c=data.charAt(i);
            if(quoted) {
                if(c!='"') field.append(c);
                else if(i+1<data.length() && data.charAt(i+1)=='"') {field.append(c);i++;}
                else {quoted=false;closed=true;}
                continue;
            }
            if(c==',' || c=='\n' || c=='\r') {
                row.add(field.toString());
                field.setLength(0);
                closed=false;
                if(c==',') continue;
                if(c=='\r' && i+1<data.length() && data.charAt(i+1)=='\n') i++;
                rows.add(row);
                row=new ArrayList<>();
            } else if(c=='"' && field.length()==0 && !closed) {
                quoted=true;
            } else if(closed || c=='"') throw new IOException("CSV 的引號格式有誤。");
            else field.append(c);
        }
        if(quoted) throw new IOException("CSV 有欄位的引號未關閉。");
        if(field.length()>0 || closed || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    private static String readAll(InputStream stream) throws IOException {
        if(stream==null) throw new IOException("無法讀取檔案。");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        int count;
        while((count=stream.read(buffer))!=-1) {
            if(bytes.size()+count>MAX_FILE) throw new IOException("檔案超過 8 MB。");
            bytes.write(buffer,0,count);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString();
        } catch(java.nio.charset.CharacterCodingException error) {throw new IOException("請匯入 UTF-8 編碼的檔案。");}
    }
}
