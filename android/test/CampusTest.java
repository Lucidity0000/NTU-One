package app.ntucool.companion;

import static app.ntucool.companion.CampusUrls.*;
import static app.ntucool.companion.PlannerTest.*;

final class CampusTest {
    public static void main(String[] args) {
        for (String page :
                new String[] {
                    COOL,
                    SSO,
                    STUDENT,
                    OTHER,
                    EXCHANGE,
                    COOL_HELP,
                    MAIL_HELP,
                    "https://adfs.ntu.edu.tw/adfs/ls/?SAMLRequest=fixture%2B%2F",
                    "https://wmail1.cc.ntu.edu.tw/rc/?_task=mail&_action=compose",
                    "https://wmail1.cc.ntu.edu.tw/imp/login.php",
                    "https://mail.ntu.edu.tw/owa/auth/cglogon.aspx",
                    "https://COOL.NTU.EDU.TW:443/courses/42"
                }) require(allowed(page));
        for (String page :
                new String[] {
                    null,
                    "",
                    "//cool.ntu.edu.tw/",
                    "http://cool.ntu.edu.tw/",
                    "intent://mail.ntu.edu.tw/",
                    "javascript:alert(1)",
                    "data:text/plain,ok",
                    "file:///data/foo",
                    "content://cool.ntu.edu.tw/x",
                    "https://cool.ntu.edu.tw:444/login",
                    "https://cool.ntu.edu.tw@domain.invalid/",
                    "https://someone@adfs.ntu.edu.tw/",
                    "https://cool.ntu.edu.tw\\@domain.invalid/",
                    "https://cool.ntu.edu.tw./",
                    "https://evil.cool.ntu.edu.tw",
                    "https://cool.ntu.edu.tw.invalid/",
                    "https://%63ool.ntu.edu.tw",
                    "https://wmail1.cc.ntu.edu.tw%2f.other/",
                    "https://student.ntu.edu.tw",
                    "https://homepage.ntu.edu.tw/",
                    "https://domain.invalid/?next=" + SSO
                }) require(!allowed(page));
        require(signIn(SSO) && signIn("https://adfs.ntu.edu.tw/adfs/ls/"));
        require(!signIn(EXCHANGE) && !signIn(OTHER) && !signIn(STUDENT));
        String step =
                "https://adfs.ntu.edu.tw/adfs/ls/?SAMLRequest=demo%2B&SigAlg=test&Signature=synthetic";
        require(credentialPage(step));
        for (String bad :
                new String[] {
                    null,
                    COOL,
                    SSO,
                    STUDENT,
                    EXCHANGE,
                    step.replace("https:", "http:"),
                    step.replace("adfs.ntu.edu.tw", "adfs.ntu.edu.tw.invalid"),
                    step.replace("adfs.ntu.edu.tw", "adfs.ntu.edu.tw@elsewhere.invalid"),
                    step.replace("adfs.ntu.edu.tw", "cool.ntu.edu.tw"),
                    step.replace("adfs.ntu.edu.tw", "adfs.ntu.edu.tw:444"),
                    step.replace("/ls/", "/ls/../ls/"),
                    step.replace("/ls/", "/other/"),
                    step.replace("SAMLRequest=", "other="),
                    step.replace("SigAlg=test", "SigAlg="),
                    step.replace("&Signature=synthetic", ""),
                    step + "&Signature=extra",
                    step + "#fragment",
                    step + "&extra=1"
                }) require(!credentialPage(bad));
        require(dashboard(COOL) && dashboard(COOL + "courses?term=12"));
        require(!dashboard(SSO) && !dashboard("https://adfs.ntu.edu.tw/"));
        require(!dashboard(COOL + "login?next=/courses") && !dashboard(COOL + "courses/12"));
        require(!dashboard("https://cool.ntu.edu.tw.invalid/dashboard"));
        equal(account(-1), 0);
        equal(account(7), 0);
        equal(account(2), 2);
        require(mail(OTHER) && mail(EXCHANGE) && mail(STUDENT));
        require(!mail(SSO) && !mail("https://adfs.ntu.edu.tw/"));
        equal(upgrade("http://webmail2.ntu.edu.tw/"), STUDENT);
        equal(upgrade("http://webmail.ntu.edu.tw/"), OTHER);
        equal(upgrade("http://webmail2.ntu.edu.tw/?next=x"), "");
        equal(item(SSO), "");
        equal(item(COOL + "courses/98/modules?key=sample"), COOL + "courses/98");
        String task = COOL + "courses/98/assignments/453";
        equal(item(task + "?token=private#abc"), task);
        require(task(task) && !task(COOL + "courses/98"));
        require(item("https://adfs.ntu.edu.tw/courses/98").isEmpty());
        String calendar = COOL + "feeds/calendars/user_abc-def.ics";
        require(
                feed(calendar)
                        && !feed(calendar + "?next=elsewhere")
                        && !feed(calendar + "#secret"));
        require(!feed("https://adfs.ntu.edu.tw/feeds/calendars/user_abc-def.ics"));
        equal(calendarLink(calendar.replace("https://", "webcal://")), calendar);
        equal(
                calendarLink("webcal://cool.ntu.edu.tw.invalid/feeds/calendars/user_abc-def.ics"),
                "");
        require(!uploadAllowed(SSO) && !uploadAllowed("https://adfs.ntu.edu.tw/adfs/ls/"));
        require(canDownload(task, COOL + "files/45/download"));
        require(!canDownload(task, "https://mail.ntu.edu.tw/owa/attachment/45"));
        require(!canDownload(COOL, "https://adfs.ntu.edu.tw/adfs/ls/"));
        require(!canDownload(COOL, "http://cool.ntu.edu.tw/files/56"));
        require(!canDownload(null, null));
        System.out.println(
                "PASS  campus destinations, SSO, file boundaries, planner handoffs and private feed"
                        + " links");
    }
}
