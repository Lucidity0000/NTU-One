package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.content.Context;

import java.io.File;
import java.io.IOException;

/** The campus process, native planner and launcher share one explicit color choice. */
final class Appearance {
    private Appearance() {}

    static final int BACKGROUND = 0xff0c1321,
            SURFACE = 0xff172236,
            EDGE = 0xff30415b,
            TEXT = 0xffedf3ff,
            SECONDARY = 0xffb1c1d9,
            ACCENT = 0xff92baff,
            BAD = 0xffff9688,
            GOOD = 0xff63dbc5;

    // A single file's existence is atomic across processes. No personal data is stored.
    private static File marker(Context context) {
        return new File(context.getFilesDir(), "light-theme");
    }

    static boolean dark(Context context) {
        return !marker(context).exists();
    }

    static boolean setDark(Context context, boolean dark) {
        try {
            File file = marker(context);
            if (dark) {
                if (file.exists() && !file.delete()) return false;
            } else if (!file.exists() && !file.createNewFile()) return false;
            return true;
        } catch (IOException | SecurityException failure) {
            return false;
        }
    }

    static int foreground(int c) {
        switch (c) {
            case INK:
            case 0xff374963:
                return TEXT;
            case MUTED:
            case 0xff536783:
            case 0xff62728b:
            case 0xff74849c:
            case 0xff8393aa:
                return SECONDARY;
            case BLUE:
            case 0xff376dc4:
            case 0xff1358ae:
                return ACCENT;
            case RED:
            case 0xffad3825:
                return BAD;
            case GREEN:
            case 0xff087565:
            case 0xff087c67:
            case 0xff0d423e:
                return GOOD;
            case 0xff7045ce:
                return 0xffbcabff;
            case 0xffba467c:
                return 0xffff9cd1;
            case 0xff477d31:
                return 0xffa0d987;
            case 0xffb25720:
            case 0xff87451a:
            case 0xff873f03:
            case 0xff875200:
            case 0xff924400:
            case 0xff934200:
            case 0xffba6500:
                return 0xffffbc7d;
            default:
                return c;
        }
    }

    static int background(int c) {
        switch (c) {
            case WHITE:
                return SURFACE;
            case 0xeeffffff:
                return 0xee172236;
            case FAINT:
                return BACKGROUND;
            case LINE:
            case 0xffcbd6e5:
                return EDGE;
            case LIGHT:
            case 0xffe4edff:
                return 0xff20385e;
            case 0xffe9eef6:
            case 0xffe8eef6:
            case 0xffe7edf6:
                return 0xff25354c;
            case 0xffdef7f1:
            case 0xffe4f7f0:
                return 0xff123d3c;
            case 0xfffff1df:
                return 0xff452e1f;
            case GREEN:
                return 0xff29b59e;
            case 0xff087565:
                return 0xff097566;
            case BLUE:
                return 0xff2d65d3;
            case RED:
                return 0xffbc413d;
            default:
                return c;
        }
    }
}
