package salve.presentation.ui;
import static org.junit.Assert.*;
import org.junit.Test;
public class VidaWidgetDataTest {
    @Test public void chartRejectsMalformedInsteadOfPlottingInventedValues() {
        for(double[] values:new double[][]{null,{10,Double.NaN},{Double.POSITIVE_INFINITY},{-1},{1e100}}) {
            VidaWidgetData.Series chart=VidaWidgetData.series(values,null,"kg");
            assertTrue(chart.invalid);assertEquals(0,chart.values.length);assertEquals("Datos no disponibles",chart.latest());
        }
        VidaWidgetData.Series empty=VidaWidgetData.series(new double[0],null,"kg");
        assertFalse(empty.invalid);assertEquals("Sin datos todavía",empty.latest());
    }
    @Test public void chartCopiesValuesAndLabelsAndDoesNotMislabel() {
        double[] values={10,20};String[] labels={"a","b"};
        VidaWidgetData.Series chart=VidaWidgetData.series(values,labels,"kg");
        values[1]=80;labels[1]="wrong";assertArrayEquals(new double[]{10,20},chart.values,0);
        assertEquals("b  20 kg",chart.latest());assertTrue(chart.min<chart.max);
        VidaWidgetData.Series mismatched=VidaWidgetData.series(new double[]{10},new String[]{"first","wrong"},"kg");
        assertEquals("10 kg",mismatched.latest());assertEquals(0,mismatched.labels.length);
    }
    @Test public void constantAndZeroChartHaveFiniteRange() {
        for(double[] values:new double[][]{{0},{1000,1000}}){
            VidaWidgetData.Series chart=VidaWidgetData.series(values,null,"kg");
            assertTrue(Double.isFinite(chart.min));assertTrue(Double.isFinite(chart.max));assertTrue(chart.max>chart.min);
        }
    }
    @Test public void barsDoNotMutateOrInventPositiveValues() {
        float[] input={0,2,4};float[] values=VidaWidgetData.bars(input);input[2]=100;
        assertArrayEquals(new float[]{0,2,4},values,0f);
        assertEquals(0,VidaWidgetData.barHeight(50,0,4),0f);assertEquals(25,VidaWidgetData.barHeight(50,2,4),0f);
        assertEquals(0,VidaWidgetData.barHeight(50,0,0),0f);
        assertEquals(0,VidaWidgetData.bars(new float[]{Float.NaN}).length);
        assertEquals(0,VidaWidgetData.bars(null).length);
    }
    @Test public void fractionalWidthIsActualProportion() {
        assertEquals(1f,VidaWidgetData.progressWidth(100,.01f),.00001f);
        assertEquals(0,VidaWidgetData.progressWidth(100,Float.NaN),0f);
        assertEquals(100,VidaWidgetData.progressWidth(100,1.5f),0f);
        assertTrue(Float.isNaN(VidaWidgetData.fraction(Float.POSITIVE_INFINITY)));
    }
}
