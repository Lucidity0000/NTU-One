package app.ntucool.companion;

public class NavLayoutTest {
    static void ok(boolean test) {
        if (!test) throw new AssertionError();
    }

    public static void main(String[] args) {
        NavLayout n = new NavLayout(null, null);
        ok(n.order().equals(NavLayout.DEFAULT) && n.start().equals("home"));
        n.toggle("grades");
        ok(!n.items.contains("grades"));
        n.toggle("home");
        n.toggle("grades");
        n.start("grades");
        n.move("grades", -1);
        ok(n.start().equals("grades") && n.items.indexOf("grades") == 3);
        n = new NavLayout(n.order(), n.start());
        ok(n.start().equals("grades") && n.items.indexOf("grades") == 3);
        n.toggle("grades");
        ok(n.start().equals("courses"));
        n =
                new NavLayout(
                        "x,x,grades,grades,settings,myntu,course,mail,calendar,more",
                        "nonexistent");
        ok(n.order().equals("grades,profile,myntu,mail,calendar") && n.start().equals("grades"));
        for (String legacy : new String[] {"more", "settings"}) {
            n = new NavLayout("calendar,settings,more,mail,profile,tasks,home", legacy);
            ok(n.order().equals("calendar,profile,mail,tasks,home"));
            ok(n.start().equals("profile"));
            ok(!NavLayout.PAGES.contains(legacy));
            n = new NavLayout(legacy, legacy);
            ok(n.start().equals("profile") && n.items.size() == 1);
        }
        ok(NavLayout.canonical("course").equals("course"));
        for (String id : NavLayout.PAGES) {
            n = new NavLayout(id, id);
            n.toggle(id);
            n.move(id, -1);
            n.start("invalid");
            n.toggle("invalid");
            ok(n.start().equals(id) && n.order().equals(id));
        }
        System.out.println(
                "PASS  bottom bar visibility, reordering, restart, hidden start fallback and all"
                        + " launch destinations");
    }
}
