package salve.core.compute;

/** Immutable non-secret identity of a reviewed home operation, testable without Android. */
public final class HomeBinding {
    private final String nodeId,endpoint;
    private final long owner,registry,profile;
    private final Object network;
    public HomeBinding(String nodeId,String endpoint,long owner,long registry,long profile,Object network){
        if(nodeId==null||endpoint==null||owner<0||registry<0||profile<0||network==null)throw new IllegalArgumentException("Vínculo de hogar incompleto");
        this.nodeId=nodeId;this.endpoint=endpoint;this.owner=owner;this.registry=registry;this.profile=profile;this.network=network;
    }
    public boolean current(String id,String destination,long session,long nodes,long credentials,Object activeNetwork,boolean enabled,boolean mutualTls){
        return enabled&&mutualTls&&owner==session&&registry==nodes&&profile==credentials&&nodeId.equals(id)&&endpoint.equals(destination)&&network.equals(activeNetwork);
    }
    public static boolean receiptMatches(String requested,String returned,String state){
        return requested!=null&&!requested.isEmpty()&&requested.equals(returned)&&state!=null&&!state.trim().isEmpty()&&state.length()<=100&&!"unknown".equalsIgnoreCase(state)&&!"unavailable".equalsIgnoreCase(state);
    }
    /** A home POST is never retried, even when the response or connection outcome is uncertain. */
    public static boolean retryableMethod(String method){return "GET".equals(method);}
}
