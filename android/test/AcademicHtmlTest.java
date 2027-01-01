package app.ntucool.companion;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Synthetic NTU records. The host JVM has no Android WebView. */
public final class AcademicHtmlTest {
    private static final String GRADES = "https://if190.aca.ntu.edu.tw/graderanking/index";
    private static final String EPO = "https://portal.aca.ntu.edu.tw/eportfolio/basic-info";
    private static final String EXAMPLE =
            "<table><thead><tr><th>課程名稱</th><th>學分</th><th>成績</th></tr></thead><tbody><tr><td>工程數學</td><td>3</td><td>A+</td></tr></tbody></table>";

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        AcademicHtml term =
                AcademicHtml.parse(
                        "grades",
                        GRADES,
                        "<title>Grades</title><dl><dt>Semester"
                                + " GPA</dt><dd>3.72</dd></dl><h2>113-2</h2>"
                                + EXAMPLE
                                + "<table><tr><th>系排名</th><td>9 /"
                                + " 105</td><th>學分</th><td>17</td></tr></table>");
        check(!term.interactive && term.records.groups.size() == 3);
        check(term.records.groups.get(0).rows.get(0).equals(Arrays.asList("Semester GPA", "3.72")));
        AcademicRecords.Group g = term.records.groups.get(1);
        check(g.name.equals("113-2") && g.keys.size() == 3 && g.rows.get(0).get(2).equals("A+"));
        check(term.records.groups.get(2).rows.get(0).get(1).equals("9 / 105"));
        check(term.records.groups.get(2).rows.get(1).get(1).equals("17"));
        AcademicHtml html =
                AcademicHtml.parse(
                        "portfolio",
                        EPO,
                        "<nav><a href='courses' data-i18n='menu-2-1'>Course map</a><a"
                            + " href='credits'>Graduation credits</a><a"
                            + " href='logout'>Learning</a><a href='https://example.com/'>Club"
                            + " experience</a><a href='delete?id=4'>Activity</a><a"
                            + " href='progress?token=X'>Credits</a></nav><section><p><span"
                            + " data-i18n='basic-info-department'>Major</span><span>EE</span></p><p"
                            + " hidden><span data-i18n='basic-info-value'>Hidden</span><span>Hidden"
                            + " data</span></p></section><section><h3>活動</h3><div"
                            + " class='activity-item'>校園導覽</div></section>");
        check(html.records.actions.equals(Arrays.asList("Course map", "Graduation credits")));
        check(html.destinations.get(1).equals("https://portal.aca.ntu.edu.tw/eportfolio/credits"));
        check(html.records.groups.get(0).rows.size() == 1);
        check(html.records.groups.get(0).rows.get(0).get(1).equals("EE"));
        check(html.records.groups.get(1).rows.get(0).get(0).equals("校園導覽"));
        check(
                AcademicHtml.parse(
                                "grades",
                                GRADES,
                                "<select name='Term'><option>2025</option></select>" + EXAMPLE)
                        .interactive);
        for (String page :
                new String[] {
                    "<input type='password'>",
                    "<form id='login-form'>",
                    "<div class='login-section'>",
                    "<input autocomplete='one-time-code'>"
                }) check(AcademicHtml.parse("grades", GRADES, page + EXAMPLE) == null);
        check(AcademicHtml.parse("portfolio", GRADES, EXAMPLE) == null);
        check(
                AcademicHtml.parse(
                                "grades",
                                GRADES,
                                "<title>Notice</title><table><tr><td>No items</td></tr></table>")
                        == null);
        check(
                AcademicHtml.parse(
                                "grades",
                                GRADES,
                                "<div style='display: none'>" + EXAMPLE + "</div>")
                        == null);
        check(
                AcademicHtml.parse(
                                "portfolio",
                                EPO,
                                "<form><textarea>draft</textarea><input type='text'"
                                        + " value='student'></form>")
                        == null);
        for (String url :
                new String[] {
                    "https://outside.invalid/",
                    "http://if190.aca.ntu.edu.tw/graderanking/index",
                    GRADES + "?action=delete",
                    GRADES + "?token=foo",
                    GRADES + "/../redirect",
                    GRADES + "#part",
                    GRADES + "/update",
                    GRADES + ".pdf",
                    "https://web2.cc.ntu.edu.tw/p/s/login2/p1.php",
                    EPO
                }) {
            check(!AcademicHtml.safe("grades", url));
            check(AcademicHtml.parse("grades", url, EXAMPLE) == null);
        }
        check(
                AcademicHttp.decode(
                                EXAMPLE.getBytes(Charset.forName("Big5")),
                                "text/html; charset=Big5")
                        .equals(EXAMPLE));
        check(
                AcademicHttp.decode(EXAMPLE.getBytes(StandardCharsets.UTF_8), "text/html")
                        .equals(EXAMPLE));
        AcademicHtml mix =
                AcademicHtml.parse(
                        "portfolio",
                        EPO,
                        "<main><div class='info'><span"
                            + " data-i18n='teacher-info-name'>導師姓名：</span>徐老師</div><div><span"
                            + " data-i18n='club-position'>職別</span><span"
                            + " data-i18n='club-title'>職稱</span></div>"
                            + "<h2>社團經歷</h2><table><tr><th>學年期</th><th>社團名稱</th><th>職稱</th></tr><tr><td"
                            + " rowspan='2'>114-2</td><td>棋社</td><td>社長</td></tr><tr><td>電影社</td><td>社員</td></tr></table><h3>服務學習</h3><div"
                            + " class='activity-item'><a href='#'>校園導覽</a></div><div"
                            + " class='overlay'><div class='activity-item'>Private"
                            + " dialog</div></div></main>");
        check(mix.records.groups.size() == 3);
        check(mix.records.groups.get(0).rows.size() == 1);
        check(mix.records.groups.get(0).rows.get(0).equals(Arrays.asList("導師姓名", "徐老師")));
        AcademicRecords.Group clubs = mix.records.groups.get(1);
        check(clubs.rows.get(1).equals(Arrays.asList("114-2", "電影社", "社員")));
        check(clubs.primary(clubs.rows.get(1)) == 1);
        check(mix.records.groups.get(2).rows.get(0).equals(Arrays.asList("校園導覽")));
        AcademicHtml responsive =
                AcademicHtml.parse(
                        "grades",
                        GRADES,
                        "<title>成績</title><table><tr><td data-label='課程中文名稱'>線性代數</td><td"
                                + " data-label='課程英文名稱'>Linear Algebra</td><td"
                                + " data-label='Grade'>A</td></tr></table>");
        AcademicRecords.Group dual = responsive.records.groups.get(0);
        check(
                dual.primary(dual.rows.get(0), true) == 0
                        && dual.primary(dual.rows.get(0), false) == 1);
        check(dual.repeated(dual.rows.get(0), 1, 0));
        check(dual.title(Arrays.asList("線性代數 線性代數"), 0).equals("線性代數"));
        check(AcademicRecords.listed(responsive.records.listedCourses(), "Linear Algebra", ""));
        check(AcademicRecords.listed(responsive.records.listedCourses(), "線性代數", ""));
        AcademicRecords.Group styles = new AcademicRecords.Group();
        styles.keys.addAll(
                Arrays.asList("課程（中）名稱", "Course English Name", "Other", "Credits", "Grade"));
        java.util.List<String> fields =
                Arrays.asList("線性代數", "Linear Algebra / 線性代數", "Linear Algebra", "3", "A+");
        check(styles.primary(fields, false) == 1 && styles.primary(fields, true) == 0);
        check(styles.repeated(fields, 1, 2) && !styles.repeated(fields, 1, 3));
        AcademicRecords.Group statuses = new AcademicRecords.Group();
        statuses.keys.addAll(Arrays.asList("Course name", "Grade status", "Grade", "Credits"));
        fields = Arrays.asList("Calculus", "Published", "A", "3");
        check(
                statuses.status(fields, 0) == 1
                        && statuses.highlight(fields, 0) == 2
                        && !statuses.pending(fields));
        fields = Arrays.asList("Calculus", "Pending", "", "3");
        check(statuses.status(fields, 0) == 1 && statuses.pending(fields));
        fields = Arrays.asList("Calculus", "", "Not yet released", "3");
        check(statuses.status(fields, 0) == 2 && statuses.pending(fields));
        fields = Arrays.asList("Calculus", "", "尚未登錄", "3");
        check(statuses.status(fields, 0) == 2 && statuses.pending(fields));
        fields = Arrays.asList("Calculus", "", "—", "3");
        check(statuses.status(fields, 0) == -1 && statuses.pending(fields));
        fields = Arrays.asList("Calculus", "Calculus", "A", "3");
        check(statuses.status(fields, 0) == -1 && !statuses.pending(fields));
        statuses.keys.clear();
        statuses.keys.addAll(
                Arrays.asList("Course name", "Enrollment status", "Published grade", "Official"));
        fields = Arrays.asList("Calculus", "Enrolled", "A+", "Yes");
        check(statuses.highlight(fields, 0) == 2 && statuses.status(fields, 0) == 3);
        check(statuses.statusText(fields, 3).equals("Official  Yes"));
        fields = Arrays.asList("Calculus", "Enrolled", "Withheld", "");
        check(statuses.status(fields, 0) == 2 && statuses.pending(fields));
        statuses.keys.clear();
        statuses.keys.addAll(Arrays.asList("課程名稱", "修課狀態", "成績", "是否公布"));
        fields = Arrays.asList("微積分", "修習中", "", "否");
        check(statuses.status(fields, 0) == 3 && statuses.statusText(fields, 3).equals("是否公布  否"));
        for (boolean zh : new boolean[] {true, false}) {
            AcademicRecords.Group sample = AcademicRecords.example("grades", zh).groups.get(1);
            check(sample.status(sample.rows.get(0), 0) == 3);
            check(sample.highlight(sample.rows.get(0), 0) == 2);
            check(sample.status(sample.rows.get(4), 0) == 3 && sample.pending(sample.rows.get(4)));
        }
        int[] reads = {0};
        AcademicHttp transport =
                new AcademicHttp(
                        new AcademicHttp.Cookies() {
                            public String cookie(String url) {
                                reads[0]++;
                                return null;
                            }

                            public void save(String url, String cookie) {
                                throw new AssertionError();
                            }
                        });
        check(transport.read("grades", EPO, true) == null && reads[0] == 0);
        check(transport.read("grades", GRADES, true) == null && reads[0] == 1);
        transport.cancel();
        check(transport.read("grades", GRADES, true) == null && reads[0] == 1);
        System.out.println(
                "PASS  native academic parser, grade/portfolio navigation, private form exclusion,"
                        + " session and charset handling");
    }
}
