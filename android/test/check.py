"""Run Android's JSON implementation and the planner core on the host JVM."""
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile
import os
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
SDK = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or ".")
SDK_SOURCES = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else SDK / "sources"
JAVA = ROOT / "android/src/app/ntucool/companion"
NAMES = ["JSON", "JSONObject", "JSONArray", "JSONException", "JSONTokener", "JSONStringer"]


def run(*command):
    subprocess.run(command, cwd=ROOT, check=True)


def sources():
    # Only the six org.json files are used. Never modify the SDK.
    if SDK_SOURCES.is_file():
        with ZipFile(SDK_SOURCES) as archive:
            return {k: archive.read(f"src/org/json/{k}.java").decode() for k in NAMES}
    files = sorted(SDK_SOURCES.glob("**/org/json/JSONObject.java"), reverse=True)
    if not files:
        raise SystemExit("Install Android SDK sources (API 35) or pass the Google sources ZIP path.")
    return {k: (files[0].parent / (k + ".java")).read_text() for k in NAMES}


with TemporaryDirectory() as temp:
    dest = Path(temp)
    for name, text in sources().items():
        # System and nullability annotations are private to the Android OS compile.
        text = re.sub(r"^import (static android|android\.|libcore\.).*?;\s*$", "", text, flags=re.M)
        text = re.sub(r"@(UnsupportedAppUsage|SystemApi\(client = MODULE_LIBRARIES\)|NonNull|Nullable)\s*", "", text)
        (dest / (name + ".java")).write_text(text)
    run("node", "--experimental-strip-types", "android/assets.mjs", dest)
    run("bash", "android/records-deps.sh")
    parser = ROOT / "android/build/records/jsoup-1.18.3.jar"
    run("java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8", "-classpath", parser, "-d", dest,
        JAVA / "WebmailSnapshot.java", ROOT / "android/test/WebmailSnapshotTest.java",
        JAVA / "WebmailMessage.java", JAVA / "MailLink.java",
        JAVA / "NavLayout.java", ROOT / "android/test/NavLayoutTest.java",
        JAVA / "AcademicLogin.java", ROOT / "android/test/AcademicLoginTest.java",
        JAVA / "GradeRefresh.java", ROOT / "android/test/GradeRefreshTest.java",
        JAVA / "CoolGradePage.java", ROOT / "android/test/CoolGradePageTest.java",
        JAVA / "GradePlan.java", ROOT / "android/test/GradePlanTest.java",
        JAVA / "WidgetTasks.java", ROOT / "android/test/WidgetTasksTest.java",
        JAVA / "CourseCache.java", ROOT / "android/test/CourseCacheTest.java",
        JAVA / "CourseData.java", JAVA / "HomeworkData.java", JAVA / "Homework.java", JAVA / "WorkFile.java", JAVA / "HomeworkHttp.java", ROOT / "android/test/HomeworkTest.java",
        JAVA / "CourseApi.java", JAVA / "CourseTransfer.java", ROOT / "android/test/CourseApiTest.java",
        JAVA / "NativeOffice.java", ROOT / "android/test/NativeOfficeTest.java",
        JAVA / "AcademicHttp.java", JAVA / "AcademicHtml.java", ROOT / "android/test/AcademicHtmlTest.java",
        ROOT / "android/test/AcademicHttpTest.java",
        *dest.glob("*.java"), JAVA / "Board.java", JAVA / "TaskCalendar.java", JAVA / "GoogleDates.java", ROOT / "android/test/GoogleDatesTest.java", JAVA / "HomeLayout.java", JAVA / "TermDates.java", JAVA / "PlannerCalendar.java", JAVA / "CampusUrls.java",
        JAVA / "PortalDirectory.java", JAVA / "PortalRoute.java", JAVA / "AcademicRecords.java",
        JAVA / "CampusBuildings.java", ROOT / "android/test/BuildingsTest.java",
        JAVA / "CourseTimetable.java", JAVA / "CatalogSchedule.java", JAVA / "ScheduleImport.java",
        ROOT / "android/test/ScheduleTest.java",
        JAVA / "CourseCatalog.java", ROOT / "android/test/CourseCatalogTest.java",
        ROOT / "android/test/UniversityTest.java", JAVA / "MyNtuSites.java", JAVA / "MyNtuOptions.java", ROOT / "android/test/MyNtuOptionsTest.java",
        JAVA / "GradeStats.java", ROOT / "android/test/GradeStatsTest.java",
        JAVA / "LoginAccess.java", ROOT / "android/test/LoginAccessTest.java",
        JAVA / "ForegroundLogin.java", ROOT / "android/test/ForegroundLoginTest.java",
        JAVA / "CoolApi.java", ROOT / "android/test/CoolApiTest.java",
        JAVA / "CoolRecords.java", ROOT / "android/test/CoolRecordsTest.java",
        ROOT / "android/test/PlannerTest.java", ROOT / "android/test/CampusTest.java")
    for suite in ["BuildingsTest", "ScheduleTest", "GoogleDatesTest", "AcademicLoginTest", "GradeRefreshTest", "WebmailSnapshotTest", "NavLayoutTest", "CoolGradePageTest", "GradePlanTest", "CourseApiTest", "CourseCacheTest", "WidgetTasksTest", "HomeworkTest", "NativeOfficeTest"]:
        run("java", "-classpath", os.pathsep.join(map(str, [dest, parser])), "app.ntucool.companion." + suite)
    run("java", "-classpath", os.pathsep.join(map(str, [dest, parser])), "app.ntucool.companion.AcademicHtmlTest")
    run("java", "-classpath", os.pathsep.join(map(str, [dest, parser])), "app.ntucool.companion.AcademicHttpTest")
    run("java", "-classpath", dest, "app.ntucool.companion.LoginAccessTest")
    run("java", "-classpath", dest, "app.ntucool.companion.ForegroundLoginTest")
    run("java", "-classpath", dest, "app.ntucool.companion.CourseCatalogTest")
    run("java", "-classpath", dest, "app.ntucool.companion.UniversityTest")
    run("java", "-classpath", dest, "app.ntucool.companion.CampusTest")
    run("java", "-classpath", dest, "app.ntucool.companion.MyNtuOptionsTest")
    run("java", "-classpath", dest, "app.ntucool.companion.CoolRecordsTest")
    run("java", "-classpath", os.pathsep.join(map(str,[dest,parser])), "app.ntucool.companion.CoolApiTest")
    run("java", "-classpath", dest, "app.ntucool.companion.GradeStatsTest")
    run("java", "-classpath", os.pathsep.join(map(str,[dest,parser])), "app.ntucool.companion.PlannerTest", dest / "mobile/demo.json", dest)
    run("node", "--experimental-strip-types", "android/test/interoperability.mjs", dest)
