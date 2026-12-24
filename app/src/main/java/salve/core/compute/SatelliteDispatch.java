package salve.core.compute;
import java.util.function.BooleanSupplier;
import salve.core.ModelResult;
/** Legacy dispatch remains suspended without individual authorization. */
@Deprecated public final class SatelliteDispatch {
    public SatelliteDispatch(ComputeHttpTransport transport){}
    public ModelResult compute(ComputeNode node,String prompt,BooleanSupplier stopped){return null;}
}
