package com.win11.taskmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class GraphView extends View {
    private float[] values = new float[0];
    private float[] values2 = null;
    private float maxVal = 100f;
    private int lineColor = Ui.ACCENT;
    private int lineColor2 = Ui.PURPLE;
    private String topLeftText = "";

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GraphView(Context context) {
        super(context);
        bgPaint.setColor(Ui.CARD_DARK);
        bgPaint.setStyle(Paint.Style.FILL);
        borderPaint.setColor(Color.parseColor("#3A3A3A"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(Ui.dp(context, 1));

        gridPaint.setColor(Color.parseColor("#303030"));
        gridPaint.setStrokeWidth(1f);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(Ui.dp(context, 2.2f));
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        linePaint2.setStyle(Paint.Style.STROKE);
        linePaint2.setStrokeWidth(Ui.dp(context, 1.8f));
        linePaint2.setStrokeCap(Paint.Cap.ROUND);
        linePaint2.setStrokeJoin(Paint.Join.ROUND);

        textPaint.setTextSize(Ui.dp(context, 10));
        textPaint.setColor(Color.parseColor("#8C8C8C"));
    }

    public void setData(List<Float> history, float max, String scaleLabel, int color) {
        setData(history, null, max, scaleLabel, color, Ui.PURPLE);
    }

    public void setData(List<Float> history, List<Float> history2, float max, String scaleLabel, int color, int color2) {
        if (history != null) {
            values = new float[history.size()];
            for (int i = 0; i < history.size(); i++) {
                Float v = history.get(i);
                values[i] = v == null ? 0f : Math.max(0f, v);
            }
        } else {
            values = new float[0];
        }
        if (history2 != null) {
            values2 = new float[history2.size()];
            for (int i = 0; i < history2.size(); i++) {
                Float v = history2.get(i);
                values2[i] = v == null ? 0f : Math.max(0f, v);
            }
        } else {
            values2 = null;
        }
        maxVal = max > 0f ? max : 1f;
        lineColor = color;
        lineColor2 = color2;
        topLeftText = scaleLabel == null ? "" : scaleLabel;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = Ui.dp(getContext(), 6);
        canvas.drawRoundRect(0, 0, w, h, r, r, bgPaint);

        float padL = Ui.dp(getContext(), 6);
        float padR = w - Ui.dp(getContext(), 6);
        float padT = Ui.dp(getContext(), 20);
        float padB = h - Ui.dp(getContext(), 8);
        float gh = Math.max(1f, padB - padT);

        for (int i = 0; i <= 5; i++) {
            float y = padT + gh * i / 5f;
            canvas.drawLine(padL, y, padR, y, gridPaint);
        }
        for (int j = 0; j <= 6; j++) {
            float x = padL + (padR - padL) * j / 6f;
            canvas.drawLine(x, padT, x, padB, gridPaint);
        }

        if (!topLeftText.isEmpty()) {
            canvas.drawText(topLeftText, padL + Ui.dp(getContext(), 4), Ui.dp(getContext(), 14), textPaint);
        }

        drawSeries(canvas, values, lineColor, true, padL, padR, padT, gh);
        if (values2 != null) {
            drawSeries(canvas, values2, lineColor2, false, padL, padR, padT, gh);
        }

        canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, r, r, borderPaint);
    }

    private void drawSeries(Canvas canvas, float[] vals, int color, boolean withFill,
                            float padL, float padR, float padT, float gh) {
        if (vals == null || vals.length < 2) return;
        Path path = new Path();
        int n = vals.length;
        float spanX = padR - padL;
        for (int i = 0; i < n; i++) {
            float x = padL + spanX * i / (n - 1);
            float norm = vals[i] / maxVal;
            if (norm > 1f) norm = 1f;
            if (norm < 0f) norm = 0f;
            float y = padT + gh * (1f - norm);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        linePaint.setColor(color);
        linePaint2.setColor(color);

        if (withFill) {
            Path fillPath = new Path(path);
            fillPath.lineTo(padR, padT + gh);
            fillPath.lineTo(padL, padT + gh);
            fillPath.close();
            int topCol = (color & 0x00FFFFFF) | 0x3E000000;
            int botCol = (color & 0x00FFFFFF) | 0x05000000;
            fillPaint.setShader(new LinearGradient(0, padT, 0, padT + gh, topCol, botCol, Shader.TileMode.CLAMP));
            canvas.drawPath(fillPath, fillPaint);
        }
        if (withFill) canvas.drawPath(path, linePaint);
        else canvas.drawPath(path, linePaint2);
    }
}
