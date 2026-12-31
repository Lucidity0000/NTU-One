package app.ntucool.companion;

import static app.ntucool.companion.CampusUrls.*;
import static app.ntucool.companion.PlannerTest.*;

final class CampusTest {
    private static void myNtuLogin() {
        String origin = "https://web2.cc.ntu.edu.tw";
        String form = origin + "/p/s/login2/p1.php";
        equal(MyNtuSites.LOGIN_ORIGIN, origin);
        require(MyNtuSites.credentialPage(form) && !credentialPage(form));
        require(myNtu(form) && !signIn(form) && !uploadAllowed(form));
        equal(MyNtuSites.automaticEntry(form, false), "");
        for (String page :
                new String[] {
                    null,
                    "",
                    MYNTU,
                    COOL,
                    SSO,
                    STUDENT,
                    "https://adfs.ntu.edu.tw/adfs/ls/",
                    form.replace("https:", "http:"),
                    form.replace(origin, origin + ":443"),
                    form.replace(origin, origin + ":8443"),
                    form.replace(origin, origin + ".invalid"),
                    form.replace(origin, origin + "@example.invalid"),
                    form.replace(origin, "https://example.invalid@web2.cc.ntu.edu.tw"),
                    form.replace("p1.php", "p6.php?url=demo"),
                    form.replace("p1.php", "P1.php"),
                    form.replace("p1.php", "./p1.php"),
                    form.replace("p1.php", "%701.php"),
                    form.replace("p1.php", "another/../p1.php"),
                    form + "?",
                    form + "?next=demo",
                    form + "#",
                    form + "#next",
                    form + "/"
                }) require(!MyNtuSites.credentialPage(page));
        for (boolean zh : new boolean[] {true, false}) {
            String login = MYNTU + "login.aspx" + (zh ? "" : "?lang=eng");
            equal(MyNtuSites.signIn(zh), login);
            equal(MyNtuSites.automaticEntry(login, zh), login);
            equal(MyNtuSites.automaticEntry(MYNTU, zh), login);
            equal(MyNtuSites.automaticEntry(null, zh), "");
            equal(MyNtuSites.automaticEntry(SSO, zh), "");
            equal(MyNtuSites.automaticEntry(login + "#other", zh), "");
            equal(MyNtuSites.automaticEntry(origin + "/p/s/login2/p6.php?url=demo", zh), "");
            for (MyNtuSites.Site site : MyNtuSites.CORE) {
                String url = site.url(zh);
                String entry = MyNtuSites.automaticEntry(url, zh);
                switch (site.id) {
                    case "portal":
                        equal(entry, login);
                        break;
                    case "classic":
                        equal(entry, CourseCatalog.LEGACY_LOGIN);
                        break;
                    case "courses":
                        equal(entry, CourseCatalog.MODERN_LOGIN);
                        break;
                    case "leave":
                    case "records":
                    case "grades":
                        equal(entry, url);
                        break;
                    case "portfolio":
                        equal(entry, "https://portal.aca.ntu.edu.tw/eportfolio/login");
                        break;
                    default:
                        equal(entry, "");
                }
                if (!entry.isEmpty()) {
                    require(myNtu(entry) && !MyNtuSites.credentialPage(entry));
                    equal(MyNtuSites.automaticEntry(entry, zh), entry);
                }
                equal(MyNtuSites.automaticEntry(url + "#other", zh), "");
                equal(MyNtuSites.automaticEntry(url + "?other", zh), "");
                equal(MyNtuSites.automaticEntry(url.replace("https:", "http:"), zh), "");
            }
        }
    }

    private static void portal() {
        require(MyNtuSites.find(null) == null && MyNtuSites.find("unknown") == null);
        equal(MyNtuSites.find("portal").url(true), MYNTU + "?lang=tw");
        equal(MyNtuSites.find("portal").url(false), MYNTU + "?lang=eng");
        for (MyNtuSites.Site site : MyNtuSites.CORE) {
            require(MyNtuSites.find(site.id) == site);
            for (boolean zh : new boolean[] {true, false}) {
                String url = site.url(zh);
                equal(plannerLink(url), url);
                require(myNtu(url) && destination(url, false, true));
                require(!destination(url, false, false) && !destination(url, true, false));
                require(!destination(url, true, true) && !signIn(url));
                require(!mail(url) && !credentialPage(url) && !dashboard(url));
                require(!uploadAllowed(url) && !canDownload(url, url) && !canDownload(COOL, url));
                require(!feed(url) && item(url).isEmpty());
                require(storageOrigin("https://" + host(url)));
                String title = site.id.equals("portal") ? "myNTU" : "myNTU · " + site.label(zh);
                equal(MyNtuSites.title(url, zh), title);
            }
        }
        String auth = "https://web2.cc.ntu.edu.tw/p/s/login2/";
        require(storageOrigin("https://web2.cc.ntu.edu.tw"));
        require(!storageOrigin("https://my.ntu.edu.tw.invalid"));
        for (String url :
                new String[] {
                    MyNtuSites.signIn(true),
                    MyNtuSites.signIn(false),
                    "https://my.ntu.edu.tw/portal/portal.aspx?ec=fixture%2F%2B",
                    auth + "p6.php?url=https%3A%2F%2Fmy.ntu.edu.tw%2F",
                    auth + "p1.php",
                    "https://portal.aca.ntu.edu.tw/sso-gateway/login?target=fixture"
                }) {
            require(myNtu(url) && !credentialPage(url) && !signIn(url));
            require(destination(url, false, true) && !destination(url, false, false));
            require(!destination(url, true, false) && !uploadAllowed(url));
            equal(MyNtuSites.title(url, false), "myNTU · Sign in");
        }
        for (String url :
                new String[] {SSO, COOL, "https://adfs.ntu.edu.tw/adfs/ls/", STUDENT, EXCHANGE})
            require(
                    !myNtu(url)
                            && !destination(url, false, true)
                            && destination(url, false, false)
                            && destination(url, true, false) == signIn(url));
        for (String bad :
                new String[] {
                    "http://my.ntu.edu.tw/v2/",
                    "https://my.ntu.edu.tw.invalid/v2/",
                    "https://my.ntu.edu.tw:444/v2/",
                    "https://my.ntu.edu.tw@web2.cc.ntu.edu.tw/p/s/login2/",
                    "https://my.ntu.edu.tw/v2extra/",
                    MYNTU + "../admin",
                    MYNTU + "%2e%2e/login.aspx",
                    MYNTU + "a%2fb",
                    MYNTU + "%5c..",
                    MYNTU + "x//y",
                    "https://web2.cc.ntu.edu.tw/",
                    "https://web2.cc.ntu.edu.tw/p/s/login2other/p1.php",
                    "https://if190.aca.ntu.edu.tw/unrelated",
                    "https://portal.aca.ntu.edu.tw/other",
                    "https://nol.ntu.edu.tw/foo",
                    "https://www.aca.ntu.edu.tw/w/aca/calendarextra",
                    "https://ann.cc.ntu.edu.tw/other"
                }) {
            require(!allowed(bad) && !myNtu(bad) && !destination(bad, false, true));
            require(plannerLink(bad).isEmpty());
        }
    }

    public static void main(String[] args) {
        myNtuLogin();
        portal();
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
                "PASS  campus destinations, isolated myNTU and COOL SSO, file boundaries, planner"
                        + " handoffs and private feed links");
    }
}
