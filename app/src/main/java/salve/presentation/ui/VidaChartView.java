package salve.presentation.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.util.Locale;

/** Gráfica de línea sencilla para la evolución de un ejercicio (sin librerías). */
final class VidaChartView extends View {
    private VidaWidgetData.Series data = VidaWidgetData.series(new double[0],null,"");
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
            grid = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    VidaChartView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        line.setColor(VidaUi.BLUE); line.setStrokeWidth(3 * d); line.setStyle(Paint.Style.STROKE); line.setStrokeJoin(Paint.Join.ROUND);
        dot.setColor(VidaUi.BLUE);
        grid.setColor(Color.rgb(60, 60, 64)); grid.setStrokeWidth(1 * d);
        text.setColor(VidaUi.MUTED); text.setTextSize(12 * c.getResources().getDisplayMetrics().scaledDensity);
        fill.setColor(Color.argb(50, 30, 136, 229)); fill.setStyle(Paint.Style.FILL);
    }

    void setData(double[] values, String[] labels, String unit) {
        data = VidaWidgetData.series(values,labels,unit);
        setContentDescription(data.values.length==0?data.latest():"Gráfica, último valor: "+data.latest());
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float d = getResources().getDisplayMetrics().density;
        VidaWidgetData.Series sample=data;
        double[] values=sample.values;
        String[] labels=sample.labels;
        double min=sample.min,max=sample.max;
        float left=Math.max(44*d,text.measureText(String.format(Locale.ROOT,"%.0f",max))+8*d);
        float right=getWidth()-12*d,top=12*d,bottom=getHeight()-Math.max(24*d,text.getTextSize()*1.7f);
        if (values.length==0) { canvas.drawText(sample.latest(),4*d,Math.max(text.getTextSize(),getHeight()/2f),text);return; }
        if (left>=right || top>=bottom) return;
        for (int i = 0; i <= 3; i++) {
            float y = bottom - (bottom - top) * i / 3f;
            canvas.drawLine(left, y, right, y, grid);
            double v = min + (max - min) * i / 3;
            canvas.drawText(String.format(Locale.ROOT, "%.0f", v), 4 * d, y + 4 * d, text);
        }
        Path path = new Path(), area = new Path();
        float step = values.length == 1 ? 0 : (right - left) / (values.length - 1);
        for (int i = 0; i < values.length; i++) {
            float x = values.length == 1 ? (left + right) / 2 : left + step * i;
            float y = (float) (bottom - (bottom - top) * (values[i] - min) / (max - min));
            if (i == 0) { path.moveTo(x, y); area.moveTo(x, bottom); area.lineTo(x, y); }
            else { path.lineTo(x, y); area.lineTo(x, y); }
            if (i == values.length - 1) { area.lineTo(x, bottom); area.close(); }
            canvas.drawCircle(x, y, (i == values.length - 1 ? 5 : 3) * d, dot);
        }
        canvas.drawPath(area, fill);
        canvas.drawPath(path, line);
        String last=sample.latest();
        float w=text.measureText(last),baseline=getHeight()-6*d;
        if(w<=right-left) {
            float lastX=right-w;
            if(labels.length>1&&text.measureText(labels[0])+left+8*d<lastX) canvas.drawText(labels[0],left,baseline,text);
            canvas.drawText(last,lastX,baseline,text);
        }
    }
}
