package app.ntucool.companion;

public final class AcademicLoginTest {
    private static final String LOGIN = MyNtuSites.LOGIN_ORIGIN + "/p/s/login2/p1.php";

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    public static void main(String[] args) {
        // The first visit can have several redirects. None may be mistaken for the
        // requested university service when the native progress surface is visible.
        for (String auth :
                new String[] {
                    MyNtuSites.signIn(true),
                    MyNtuSites.signIn(false),
                    LOGIN,
                    MyNtuSites.LOGIN_ORIGIN + "/p/s/login2/p6.php?url=demo",
                    MyNtuSites.LOGIN_ORIGIN + "/p/s/login2/verify.php",
                    MyNtuSites.find("leave").url,
                    MyNtuSites.find("records").url,
                    CourseCatalog.LEGACY_LOGIN,
                    CourseCatalog.MODERN_LOGIN,
                    "https://nol2.aca.ntu.edu.tw/nol/auth.php",
                    "https://adfs.ntu.edu.tw/adfs/ls/?challenge=sample"
                }) check(MyNtuSites.signingIn(auth));
        for (String service :
                new String[] {
                    MyNtuSites.find("portal").url,
                    MyNtuSites.find("events").url,
                    MyNtuSites.find("grades").url,
                    MyNtuSites.find("portfolio").url,
                    CourseCatalog.MODERN,
                    CourseCatalog.legacy(true),
                    CourseCatalog.legacy(false),
                    "https://my.ntu.edu.tw/stuLeaveManagement/index.aspx"
                }) check(!MyNtuSites.signingIn(service));

        AcademicLogin flow = new AcademicLogin();
        // An already active NTU session can serve the initial report. A report reload
        // can be the first page that actually asks for sign-in.
        flow.detach();
        int page = flow.attach();
        for (String ignored :
                new String[] {
                    null,
                    MyNtuSites.find("grades").url,
                    MyNtuSites.find("portfolio").url,
                    MyNtuSites.LOGIN_ORIGIN + "/p/s/login2/p6.php?url=demo",
                    LOGIN + "?redirect=demo",
                    LOGIN.replace("web2.cc", "fake"),
                    LOGIN.replace("https:", "http:"),
                    LOGIN.replace("p1.php", "step2.php")
                }) check(!flow.claim(page, ignored, 0, true, true));

        check(!flow.claim(page, LOGIN, 10, false, true));
        check(!flow.claim(page, LOGIN, 20, true, false));
        check(flow.waiting(page, LOGIN, 30));
        flow.detach();
        int next = flow.attach();
        check(!flow.claim(page, LOGIN, 40, true, true));
        check(flow.claim(next, LOGIN, 120, true, true));
        check(!flow.claim(next, LOGIN, 121, true, true));
        check(!flow.claim(flow.attach(), LOGIN, 0, true, true));

        AcademicLogin manual = new AcademicLogin();
        int opened = manual.attach();
        manual.interrupt();
        check(!manual.claim(opened, LOGIN, 1, true, true));
        check(!manual.claim(manual.attach(), LOGIN, 2, true, true));

        AcademicLogin expired = new AcademicLogin();
        int after = expired.attach();
        check(!expired.claim(after, LOGIN, -1, true, true));
        check(!expired.claim(after, LOGIN, AcademicLogin.WAIT_MS, true, true));
        System.out.println(
                "PASS  academic sign-in waits for the active visible form, ignores redirects, stale"
                        + " callbacks, interruption, timeout and duplicate attempts");
    }
}
