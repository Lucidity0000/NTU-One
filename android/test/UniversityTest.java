package app.ntucool.companion;

import static app.ntucool.companion.MyNtuSites.*;

import java.util.HashSet;
import java.util.Set;

public final class UniversityTest {
    static void check(boolean truth) {
        if (!truth) throw new AssertionError();
    }

    private static void directory() {
        Set<String> ids = new HashSet<>(), categories = new HashSet<>();
        MyNtuOptions choices = new MyNtuOptions("courses,grades,leave", "leave", "zh", true, null);
        check("courses,grades,leave".equals(choices.ids()));
        check(choices.start == find("leave"));
        check(choices.services.contains(find("classic")));
        check("https://course.ntu.edu.tw/".equals(find("courses").url));
        choices.include(find("leave"), false);
        check(choices.start == null && choices.ids().equals("courses,grades"));
        for (Site s : ALL) {
            check(find(s.id) == s && !s.id.contains(",") && ids.add(s.id));
            choices.include(s, true);
            choices.include(s, true);
            check(choices.services.contains(s));
            PortalDirectory.Entry e = PortalDirectory.find(s.id);
            if (e == null) continue;
            categories.add(s.category(true));
            check(s.en.length() > 0 && s.zh.length() > 0);
            for (boolean zh : new boolean[] {false, true}) {
                String direct = s.url(zh);
                PortalRoute r = PortalRoute.launch(s.id, direct, zh);
                check(r != null && r.entry == e && !r.origin.isEmpty());
                check(r.accepts(direct) && r.accepts(r.start(zh, true)));
                check(CampusUrls.storageOrigin("https://" + r.origin));
                check(!r.accepts("https://" + r.origin + ".invalid/"));
                check(!r.accepts("https://" + r.origin + "@invalid.test/"));
                check(!r.accepts("https://" + r.origin + ":444/"));
                check(!r.accepts("http://" + r.origin + "/"));
                check(!r.accepts("file:///data/local"));
                check(!r.accepts("intent://unknown"));
                check(r.accepts(LOGIN_ORIGIN + "/p/s/login2/p1.php") == r.university);
                check(r.accepts("https://my.ntu.edu.tw/v2/login.aspx") == r.university);
                check(PortalRoute.launch(s.id, direct + "#altered", zh) == null);
                check(PortalRoute.launch(s.id, direct + "?other", zh) == null);
                check(!MyNtuSites.credentialPage(direct));
            }
        }
        check(choices.services.size() == ALL.length && categories.size() == 10);
        choices.toggle(find("ntu319"));
        choices = new MyNtuOptions(choices.ids(), "ntu319", "zh", true, choices.membership());
        check(choices.start == find("ntu319") && choices.favorites.contains(choices.start));
        check(
                PortalRoute.launch("ntu319", choices.start.url, true)
                        .start(true, true)
                        .equals("https://nol2.aca.ntu.edu.tw/nol/auth.php"));
        check(MyNtuOptions.matches("catalog", "", false).size() == 3);
        check(!MyNtuOptions.matches("catalog", "", false).contains(find("ntu357")));
        check(MyNtuOptions.matches("nol.ntu.edu.tw", "", true).contains(find("classic")));
        check(MyNtuOptions.matches("成績", "", false).contains(find("grades")));
        check(MyNtuOptions.matches("ePORTFOLIO", "", true).contains(find("portfolio")));
        check(
                MyNtuOptions.matches("student area", "Students", false)
                        .contains(find("ntustudents")));
        check(MyNtuOptions.matches("student area", "Teaching", false).isEmpty());
        for (Site s : ALL) choices.include(s, false);
        check(
                choices.start == null
                        && choices.membership().isEmpty()
                        && choices.favorites.isEmpty());
        check(new MyNtuOptions("grades", "grades", "en", true, "").services.isEmpty());
        check(
                PortalRoute.launch("ntu319", "https://nol2.aca.ntu.edu.tw/nol/auth.php", false)
                        == null);
        check(PortalRoute.launch("grades", "https://example.org", true) == null);
        System.out.println(
                "PASS  "
                        + ids.size()
                        + " myNTU items, "
                        + categories.size()
                        + " directory categories, both languages, scoped launches and preference"
                        + " changes");
    }

    private static void records() {
        for (String id : new String[] {"grades", "portfolio"}) {
            for (boolean zh : new boolean[] {true, false}) {
                AcademicRecords r = AcademicRecords.example(id, zh);
                check(r != null && r.groups.size() >= 2);
                check(id.equals(AcademicRecords.service(find(id).url(zh))));
                check(
                        AcademicRecords.service(
                                        find(id).url(zh)
                                                .replace("ntu.edu.tw", "ntu.edu.tw.invalid"))
                                .isEmpty());
                check(AcademicRecords.service(find(id).url(zh).replace("https", "http")).isEmpty());
                check(r.groups.get(0).rows.size() == 3);
                check(!r.cut && r.actions.isEmpty());
            }
        }
        check(AcademicRecords.service("https://portal.aca.ntu.edu.tw/sso-gateway/login").isEmpty());
        check(AcademicRecords.service(LOGIN_ORIGIN + "/p/s/login2/p1.php").isEmpty());
        check(
                AcademicRecords.service("https://if190.aca.ntu.edu.tw/StuInfo/StudentInfo/NTULogin")
                        .isEmpty());
        String test =
                "{kind:'grades',actions:['2025'],groups:[{name:'Term',keys:['學期','科目代號','課程名稱','學分','成績'],rows:[['114-1','MAT100','數學','3','A-']]}]}";
        AcademicRecords r = AcademicRecords.parse("grades", test);
        AcademicRecords.Group g = r.groups.get(0);
        check(g.primary(g.rows.get(0)) == 2 && g.highlight(g.rows.get(0), 2) == 4);
        check(AcademicRecords.parse("portfolio", test) == null);
        check(!g.pending(g.rows.get(0)));
        check(g.pending(java.util.Arrays.asList("114-1", "MAT100", "數學", "3", "")));
        check(g.pending(java.util.Arrays.asList("114-1", "MAT100", "數學", "3", "—")));
        check(g.pending(java.util.Arrays.asList("114-1", "MAT100", "數學", "3")));
        check(!g.pending(java.util.Arrays.asList("114-1", "MAT100", "數學", "3", "0")));
        check(!g.pending(java.util.Arrays.asList("114-1", "MAT100", "數學", "3", "F")));
        check(AcademicRecords.listed(r.listedCourses(), "Math", "mat 100"));
        check(AcademicRecords.listed(r.listedCourses(), "數學", ""));
        check(!AcademicRecords.listed(r.listedCourses(), "Other", "MAT101"));
        check(AcademicRecords.parse("grades", "null") == null);
        check(AcademicRecords.parse("grades", "{kind:'grades',actions:[],groups:[]}") == null);
        check(AcademicRecords.parse("grades", new String(new char[300001])) == null);
        System.out.println(
                "PASS  native grades, rank and ePortfolio data, origin checks, labels, score"
                        + " selection and content limits");
    }

    public static void main(String[] args) {
        directory();
        records();
    }
}
