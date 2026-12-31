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

    private static void checkOwner(LocalDate date) throws Exception {
        String saved = "9876543215123456";
        List<String> calls = java.util.Collections.synchronizedList(new ArrayList<>());
        CoolApi.Transport fake =
                address -> {
                    require(address.startsWith(CoolApi.ROOT) && !address.contains(saved));
                    calls.add(address);
                    if (address.equals(CoolApi.ROOT + "users/self/profile"))
                        return respond("{id:'" + saved + "'}");
                    if (address.contains("courses?")) return respond("[{id:23,name:'Algorithms'}]");
                    return respond("[]");
                };
        try {
            new CoolApi(fake, date).read("123456");
            throw new AssertionError("Changed account was accepted");
        } catch (CoolApi.AccountChanged expected) {
            require(calls.size() == 1 && calls.get(0).equals(CoolApi.ROOT + "users/self/profile"));
        }
        calls.clear();
        for (String bad : new String[] {null, "0", "01", "12/34", "12?x=1", "12345678901234567"}) {
            try {
                new CoolApi(fake, date).read(bad);
                throw new AssertionError("Invalid owner was accepted");
            } catch (CoolApi.AccountChanged expected) {
                require(calls.isEmpty());
            }
        }
        JSONObject refreshed = new CoolApi(fake, date).read(saved);
        require(refreshed.getString("account").equals(saved));
        require(
                refreshed.getJSONArray("courses").length() == 1
                        && !refreshed.getBoolean("partial"));
        require(calls.get(0).equals(CoolApi.ROOT + "users/self/profile"));
        require(calls.get(1).startsWith(CoolApi.ROOT + "courses?"));
    }

    private static void checkOptionalIncludes(LocalDate date) throws Exception {
        List<String> calls = java.util.Collections.synchronizedList(new ArrayList<>());
        String totals = "&include%5B%5D=total_scores", stats = "&include%5B%5D=score_statistics";
        CoolApi service =
                new CoolApi(
                        url -> {
                            calls.add(url);
                            if (url.endsWith("/profile")) return respond("{id:1}");
                            if (url.contains("courses?")) {
                                require(url.contains("include%5B%5D=teachers"));
                                if (url.contains(totals)) throw new CoolApi.Denied(400);
                                return respond("[{id:2,name:'Math'},{id:3,name:'Writing'}]");
                            }
                            if (url.contains("/assignments?")) {
                                require(url.contains("include%5B%5D=submission"));
                                if (url.contains("/2/assignments?")) {
                                    if (url.endsWith("page=1")) {
                                        require(url.contains(stats));
                                        return new CoolApi.Response(
                                                "[{id:21,name:'Quiz'}]", "rel=\"next\"");
                                    }
                                    if (url.contains(stats)) throw new CoolApi.Denied(422);
                                    return respond(
                                            "[{id:22,name:'Exam',points_possible:8,submission:{score:7}}]");
                                }
                                // Another course may be in flight while this optional include
                                // is first rejected. It must still use the base endpoint.
                                require(url.contains("/3/assignments?"));
                            }
                            return respond("[]");
                        },
                        date);
        JSONObject result = service.read();
        require(!result.getBoolean("partial") && calls.size() == 14);
        require(calls.get(1).replace(totals, "").equals(calls.get(2)));
        List<String> page2 = new ArrayList<>();
        for (String url : calls)
            if (url.contains("/2/assignments?") && url.endsWith("page=2")) page2.add(url);
        require(page2.size() == 2 && page2.get(0).replace(stats, "").equals(page2.get(1)));
        Board board = new Board();
        CoolRecords.merge(board, result);
        require(
                board.size("courses") == 2
                        && board.size("tasks") == 2
                        && board.size("grades") == 1);

        for (int status : new int[] {400, 401, 403, 404, 409, 422, 429}) {
            calls.clear();
            CoolApi rejected =
                    new CoolApi(
                            url -> {
                                if (url.endsWith("/profile")) return respond("{id:1}");
                                if (url.contains("courses?"))
                                    return respond("[{id:2,name:'Math'}]");
                                calls.add(url);
                                throw new CoolApi.Denied(status);
                            },
                            date);
            require(rejected.read().getBoolean("partial"));
            // Non-optional endpoints never retry. Failure of the base request ends the fallback.
            require(calls.size() == (status == 400 || status == 422 ? 6 : 5));
        }
    }

    private static void concurrentCourses(LocalDate date) throws Exception {
        java.util.concurrent.CountDownLatch overlap = new java.util.concurrent.CountDownLatch(3);
        java.util.concurrent.atomic.AtomicInteger active =
                new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger peak =
                new java.util.concurrent.atomic.AtomicInteger();
        CoolApi api =
                new CoolApi(
                        url -> {
                            if (url.endsWith("/profile")) return respond("{id:33}");
                            if (url.contains("courses?"))
                                return respond(
                                        "[{id:4,name:'A'},{id:1,name:'B'},{id:3,name:'C'},{id:2,name:'D'}]");
                            if (url.contains("/assignments?")) {
                                int now = active.incrementAndGet();
                                peak.accumulateAndGet(now, Math::max);
                                overlap.countDown();
                                try {
                                    require(
                                            overlap.await(
                                                    10, java.util.concurrent.TimeUnit.SECONDS));
                                    String cid =
                                            url.substring(
                                                    url.indexOf("/courses/") + 9,
                                                    url.indexOf("/assignments?"));
                                    Thread.sleep(Long.parseLong(cid) * 8);
                                    return respond("[{id:5,name:'Test',course_id:" + cid + "}]");
                                } catch (InterruptedException interrupted) {
                                    throw new java.io.IOException();
                                } finally {
                                    active.decrementAndGet();
                                }
                            }
                            if (url.contains("/assignment_groups?"))
                                throw new java.io.IOException();
                            return respond("[]");
                        },
                        date);
        JSONObject data = api.read();
        require(peak.get() == 3 && data.optBoolean("partial"));
        int[] order = {4, 1, 3, 2};
        for (int i = 0; i < order.length; i++)
            require(
                    data.getJSONArray("assignments").getJSONObject(i).getInt("course_id")
                            == order[i]);
        for (boolean auth : new boolean[] {true, false}) {
            java.util.concurrent.atomic.AtomicInteger attempts =
                    new java.util.concurrent.atomic.AtomicInteger();
            try {
                new CoolApi(
                                url -> {
                                    if (url.endsWith("/profile")) return respond("{id:33}");
                                    if (url.contains("courses?"))
                                        return respond("[{id:4,name:'A'}]");
                                    if (url.contains("/assignment_groups?")) {
                                        attempts.incrementAndGet();
                                        if (auth) throw new CoolApi.SignIn();
                                        throw new CoolApi.Busy();
                                    }
                                    return respond("[]");
                                },
                                date)
                        .read();
                throw new AssertionError("Fatal service status ignored");
            } catch (CoolApi.SignIn | CoolApi.Busy expected) {
                require(attempts.get() == 1 && (expected instanceof CoolApi.SignIn) == auth);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        List<String> calls = java.util.Collections.synchronizedList(new ArrayList<>());
        LocalDate date = LocalDate.of(2026, 12, 15);
        checkOwner(date);
        concurrentCourses(date);
        checkOptionalIncludes(date);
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
                            if (address.contains("/assignment_groups?")
                                    || address.contains("/students/submissions?"))
                                return respond("[]");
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
        require(calls.size() == 13 && payload.getString("account").equals("54"));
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
                "Canvas API passed: owner validation, restricted routes, pagination, student"
                        + " profile, partial, grades, signed out, rate limit and redaction");
    }
}
