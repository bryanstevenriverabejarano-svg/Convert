package salve.presentation.ui;

import java.util.Arrays;
import java.util.Locale;

/** Pure, bounded presentation data. Does not read or write Vida records. */
final class VidaWidgetData {
    static final int MAX_POINTS=4096, MAX_BARS=366;
    private static final double MAX_VALUE=1_000_000_000d;
    private VidaWidgetData() {}

    static final class Series {
        final double[] values;
        final String[] labels;
        final String unit;
        final boolean invalid;
        final double min,max;
        Series(double[] values,String[] labels,String unit,boolean invalid,double min,double max) {
            this.values=values;this.labels=labels;this.unit=unit;this.invalid=invalid;this.min=min;this.max=max;
        }
        String latest() {
            if(values.length==0)return invalid?"Datos no disponibles":"Sin datos todavía";
            String last=labels.length==values.length?labels[labels.length-1]:"";
            String amount=String.format(Locale.ROOT,"%.1f",values[values.length-1]);
            if(amount.endsWith(".0"))amount=amount.substring(0,amount.length()-2);
            return (last.isEmpty()?"":last+"  ")+amount+(unit.isEmpty()?"":" "+unit);
        }
    }

    static Series series(double[] input,String[] labels,String unit) {
        if(input==null||input.length>MAX_POINTS)return empty(true);
        if(input.length==0)return empty(false);
        double lo=Double.MAX_VALUE,hi=0;
        double[] values=input.clone();
        for(double value:values){
            if(!Double.isFinite(value)||value<0||value>MAX_VALUE)return empty(true);
            lo=Math.min(lo,value);hi=Math.max(hi,value);
        }
        String[] dates=new String[0];
        if(labels!=null&&labels.length==values.length){
            dates=labels.clone();for(int i=0;i<dates.length;i++)dates[i]=label(dates[i],64);
        }
        double pad=Math.max(1,(hi-lo)*.15d);
        return new Series(values,dates,label(unit,24),false,Math.max(0,lo-pad),hi+pad);
    }

    private static Series empty(boolean invalid) {
        return new Series(new double[0],new String[0],"",invalid,0,1);
    }
    static String label(String s,int max) { if(s==null)return "";return s.length()>max?s.substring(0,max):s; }

    /** NaN represents unavailable, not zero percent. */
    static float fraction(float value){return Float.isFinite(value)?Math.max(0f,Math.min(1f,value)):Float.NaN;}
    static float progressWidth(float width,float value){
        float f=fraction(value);
        return Float.isFinite(width)&&width>0&&Float.isFinite(f)?width*f:0;
    }
    static float[] bars(float[] input){
        if(input==null||input.length>MAX_BARS)return new float[0];
        float[] values=Arrays.copyOf(input,input.length);
        for(float v:values)if(!Float.isFinite(v)||v<0||v>MAX_VALUE)return new float[0];
        return values;
    }
    static float barHeight(float height,float value,float max){
        if(!Float.isFinite(height)||!Float.isFinite(value)||!Float.isFinite(max)||height<=0||value<=0||max<=0)return 0;
        return height*Math.min(1f,value/max);
    }
}
