package app.zevwater;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Seven bars, oldest on the left, today on the right; a dashed line marks the goal. Full blue = goal reached. */
final class WeekChart extends View {
    private static final float BARS_DP = 96;

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int accent, track, muted, text;
    private int[] ml = new int[7];
    private String[] names = new String[7];
    private int goal = 1;

    WeekChart(Context ctx) {
        super(ctx);
        accent = Ui.color(ctx, R.color.accent);
        track = Ui.color(ctx, R.color.track);
        muted = Ui.color(ctx, R.color.muted);
        text = Ui.color(ctx, R.color.text);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1, Ui.dp(ctx, 1)));
        line.setColor(0x66FFFFFF);
        line.setPathEffect(new DashPathEffect(new float[] {Ui.dp(ctx, 4), Ui.dp(ctx, 4)}, 0));
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(Ui.sp(ctx, 13));
        label.setTypeface(Ui.MEDIUM);
        setFocusable(true); // TalkBack reads the content description set by the screen
    }

    void set(int[] ml, String[] names, int goal) {
        this.ml = ml;
        this.names = names;
        this.goal = Math.max(1, goal);
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        Paint.FontMetrics fm = label.getFontMetrics();
        int height = Ui.dp(getContext(), BARS_DP + 10) + (int) Math.ceil(fm.descent - fm.ascent);
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w), resolveSize(height, h));
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float top = 4 * d, barsH = BARS_DP * d, bottom = top + barsH;
        int max = goal;
        for (int v : ml) max = Math.max(max, v);
        float cell = getWidth() / 7f;
        float bw = Math.min(28 * d, cell * 0.56f);
        for (int i = 0; i < 7; i++) {
            float cx = cell * i + cell / 2f;
            float h = ml[i] <= 0 ? 4 * d : Math.max(6 * d, barsH * ml[i] / max);
            r.set(cx - bw / 2f, bottom - h, cx + bw / 2f, bottom);
            bar.setColor(ml[i] <= 0 ? track : ml[i] >= goal ? accent : (accent & 0x00FFFFFF) | 0x73000000);
            c.drawRoundRect(r, Math.min(bw / 2f, 8 * d), Math.min(bw / 2f, 8 * d), bar);
            label.setColor(i == 6 ? text : muted);
            c.drawText(names[i] == null ? "" : names[i], cx, bottom + 8 * d - label.ascent(), label);
        }
        float gy = bottom - barsH * goal / max;
        c.drawLine(0, gy, getWidth(), gy, line);
    }
}
