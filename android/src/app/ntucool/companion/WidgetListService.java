package app.ntucool.companion;

import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.Collections;
import java.util.List;

/** Paged delivery for older launchers and lists too long for a single Binder transaction. */
public final class WidgetListService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        return new RemoteViewsFactory() {
            private List<WidgetTasks.Row> rows = Collections.emptyList();
            private boolean zh, dark;

            @Override
            public void onCreate() {}

            @Override
            public void onDataSetChanged() {
                NextWidget.Source source = new NextWidget.Source(WidgetListService.this);
                zh = source.zh;
                WidgetTasks.Options options = NextWidget.settings(WidgetListService.this, id);
                // A launcher can ask the old factory for rows while attaching its replacement.
                // Always use the color selected with this particular widget background.
                dark =
                        intent.getBooleanExtra(
                                NextWidget.ROW_DARK,
                                options.dark(Appearance.dark(WidgetListService.this)));
                rows =
                        NextWidget.matches(id, source, intent.getData())
                                ? source.rows(options)
                                : Collections.emptyList();
            }

            @Override
            public void onDestroy() {
                rows = Collections.emptyList();
            }

            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public RemoteViews getViewAt(int position) {
                return position < 0 || position >= rows.size()
                        ? null
                        : NextWidget.task(WidgetListService.this, rows.get(position), zh, dark);
            }

            @Override
            public RemoteViews getLoadingView() {
                return null;
            }

            @Override
            public int getViewTypeCount() {
                return 1;
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public boolean hasStableIds() {
                return false;
            }
        };
    }
}
