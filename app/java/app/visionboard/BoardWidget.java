package app.visionboard;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.text.TextUtils;
import android.widget.RemoteViews;
import java.util.List;

public class BoardWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c); }

    /** Draws both home screen widgets again. */
    static void refresh(Context c) {
        PosterWidget.refresh(c);
        List<String> f = Store.focus(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.title, f.get(0));
        v.setTextViewText(R.id.body, TextUtils.join("\n", f.subList(1, f.size())));
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, BoardWidget.class), v);
    }
}
