package app.ntucool.companion;

import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class CoolApiTest {
    static void require(boolean test) {
        if (!test) throw new AssertionError();
    }

    static CoolApi.Response respond(String text) {
        return new CoolApi.Response("while(1);" + text, null);
    }

    public static void main(String[] args) throws Exception {
        List<String> calls = new ArrayList<>();
        LocalDate date = LocalDate.of(2026, 12, 15);
        CoolApi service =
                new CoolApi(
                        address -> {
                            require(address.startsWith("https://cool.ntu.edu.tw/api/v1/"));
                            calls.add(address);
                            if (address.endsWith("/users/self/profile"))
                                return respond("{id:'54',name:'Chen',primary_email:'private'}");
                            if (address.contains("courses?")) {
                                if (address.endsWith("page=1"))
                                    return new CoolApi.Response(
                                            "[{id:47,name:'設計',teachers:[{id:'private',name:'Lee'}]}]",
                                            "<https://example.invalid/courses>; rel=\"next\"");
                                return respond(
                                        "[{id:91,name:'Writing'},{id:54,name:'Unavailable',access_restricted_by_date:true}]");
                            }
                            if (address.contains("/47/assignments?"))
                                return respond(
                                        "[{id:35,name:'Reading',due_at:'2026-12-15T19:00:00Z',submission:{body:'private',score:34,graded_at:'2026-12-16T09:00:00Z'},points_possible:35},{id:36,name:'private',published:false}]");
                            if (address.contains("/91/assignments?")) throw new CoolApi.Denied();
                            if (address.contains("calendar_events?"))
                                return respond(
                                        "[{id:32,title:'Tutorial',context_code:'course_47',location_name:'Room"
                                            + " 3',start_at:'2026-12-30T11:00:00Z',end_at:'2026-12-30T12:30:00Z'}]");
                            require(
                                    address.contains("announcements?")
                                            && address.contains("course_91")
                                            && address.contains("course_47"));
                            return respond(
                                    "[{id:18,title:'News',posted_at:'2026-12-15T09:00:00Z',context_code:'course_47'},{id:16,title:'private',context_code:'course_98'}]");
                        },
                        date);
        JSONObject payload = service.read();
        require(!payload.toString().contains("private") && payload.getBoolean("partial"));
        require(calls.size() == 7 && payload.getString("account").equals("54"));
        require(payload.getJSONArray("events").length() == 1);
        Board b = new Board();
        CoolRecords.merge(b, payload);
        require(
                b.size("events") == 1
                        && b.size("courses") == 2
                        && b.size("tasks") == 1
                        && b.size("announcements") == 1
                        && b.size("grades") == 1);
        require(b.list("tasks").get(0).getString("due").equals("2026-12-16T03:00"));
        Board.read(b.json(true), true);
        try {
            new CoolApi(s -> respond("<html>"), date).read();
            throw new AssertionError();
        } catch (CoolApi.SignIn expected) {
        }
        try {
            new CoolApi(s -> respond("{id:'x/redirect'}"), date).read();
            throw new AssertionError();
        } catch (org.json.JSONException expected) {
        }
        try {
            new CoolApi(
                            s -> {
                                throw new CoolApi.Busy();
                            },
                            date)
                    .read();
            throw new AssertionError();
        } catch (CoolApi.Busy expected) {
        }
        JSONObject empty =
                new CoolApi(s -> respond(s.endsWith("/profile") ? "{id:42}" : "[]"), date).read();
        require(empty.getJSONArray("courses").length() == 0 && !empty.getBoolean("partial"));
        System.out.println(
                "Canvas API passed: restricted routes, pagination, student profile, partial,"
                        + " grades, signed out, rate limit and redaction");
    }
}
