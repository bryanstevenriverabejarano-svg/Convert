package salve.core.compute;
import org.junit.Test;
import static org.junit.Assert.*;
public class HomeBindingTest {
    private HomeBinding b(){return new HomeBinding("node-a","https://home-a.invalid",4,8,2,"wifi-a");}
    @Test public void exactNodeAndProfileOnly(){
        HomeBinding a=b();assertTrue(a.current("node-a","https://home-a.invalid",4,8,2,"wifi-a",true,true));
        assertFalse(a.current("node-b","https://home-a.invalid",4,8,2,"wifi-a",true,true));
        assertFalse(a.current("node-a","https://home-b.invalid",4,8,2,"wifi-a",true,true));
        assertFalse(a.current("node-a","https://home-a.invalid",4,9,2,"wifi-a",true,true));
        assertFalse(a.current("node-a","https://home-a.invalid",4,8,3,"wifi-a",true,true));
    }
    @Test public void revokeOnNetworkOwnerOrMutualTlsChange(){
        HomeBinding a=b();assertFalse(a.current("node-a","https://home-a.invalid",5,8,2,"wifi-a",true,true));
        assertFalse(a.current("node-a","https://home-a.invalid",4,8,2,"wifi-b",true,true));
        assertFalse(a.current("node-a","https://home-a.invalid",4,8,2,null,true,true));
        assertFalse(a.current("node-a","https://home-a.invalid",4,8,2,"wifi-a",false,true));
        assertFalse(a.current("node-a","https://home-a.invalid",4,8,2,"wifi-a",true,false));
    }
    @Test public void resultMustBeForExactEntityAndKnownState(){
        assertTrue(HomeBinding.receiptMatches("light.a","light.a","on"));
        assertFalse(HomeBinding.receiptMatches("light.a","light.b","on"));
        assertFalse(HomeBinding.receiptMatches("light.a","light.a","unknown"));
        assertFalse(HomeBinding.receiptMatches("light.a","light.a","unavailable"));
        assertFalse(HomeBinding.receiptMatches("light.a","light.a",null));
    }
    @Test public void neverRetryMutation(){assertTrue(HomeBinding.retryableMethod("GET"));assertFalse(HomeBinding.retryableMethod("POST"));assertFalse(HomeBinding.retryableMethod("PUT"));}
}
