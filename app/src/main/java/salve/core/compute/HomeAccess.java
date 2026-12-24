package salve.core.compute;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.io.IOException;
import salve.core.identity.IdentityManager;
import salve.core.identity.SessionIdentity;
import salve.core.privatefamily.FamilyVault;

/** A short-lived home screen/voice authorization bound to the exact registered node and mTLS profile. */
public final class HomeAccess {
    private final Context app;
    final ComputeNode node;
    private final HomeBinding binding;
    private final FamilyVault.Credential credential;
    private final long issued;
    private HomeAccess(Context app,ComputeNode node,HomeBinding binding,FamilyVault.Credential credential){this.app=app;this.node=node;this.binding=binding;this.credential=credential;this.issued=IdentityManager.now();}
    public static long owner(Context app){
        IdentityManager identity=IdentityManager.get(app);SessionIdentity s=identity.session();
        return identity.privateAccess()&&s.state()==SessionIdentity.State.VERIFIED_CREATOR?s.generation():-1L;
    }
    public static Network network(Context app){
        try{ConnectivityManager manager=(ConnectivityManager)app.getSystemService(Context.CONNECTIVITY_SERVICE);if(manager==null)return null;
            Network network=manager.getActiveNetwork();NetworkCapabilities caps=network==null?null:manager.getNetworkCapabilities(network);
            return caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?network:null;
        }catch(RuntimeException unavailable){return null;}
    }
    private static boolean sameNode(ComputeNode a,ComputeNode b){return a.id.equals(b.id)&&a.endpoint.equals(b.endpoint)&&a.token.equals(b.token)&&a.name.equals(b.name);}
    private static boolean usable(FamilyVault.Credential c){return c!=null&&c.ca!=null&&!c.ca.isEmpty()&&c.cert!=null&&!c.cert.isEmpty()&&c.key!=null&&!c.key.isEmpty();}
    private static boolean sameCredential(FamilyVault.Credential a,FamilyVault.Credential b){return usable(a)&&usable(b)&&java.util.Objects.equals(a.remote,b.remote)&&a.ca.equals(b.ca)&&a.cert.equals(b.cert)&&a.key.equals(b.key);}
    public static HomeAccess capture(Context context,ComputeNode requested) throws IOException {
        Context app=context.getApplicationContext();
        try{
            long owner=owner(app);Network network=network(app);if(owner<0||network==null)throw new IllegalStateException();
            ComputeNodeStore store=new ComputeNodeStore(app);long revision=store.revision();
            ComputeNode node=store.loadActive().stream().filter(n->sameNode(requested,n)).findFirst().orElseThrow(IllegalStateException::new);
            FamilyVault.Data data=new FamilyVault(app).read();FamilyVault.Credential profile=data.credentials.get(node.id);
            if(!usable(profile))throw new IllegalStateException();
            HomeAccess access=new HomeAccess(app,node,new HomeBinding(node.id,node.endpoint,owner,revision,data.revision,network),profile);
            if(!access.current())throw new IllegalStateException();return access;
        }catch(RuntimeException denied){throw new IOException("Se requiere propietario verificado, Wi-Fi y un nodo propio con perfil TLS mutuo vigente");}
    }
    public boolean current(){
        try{
            long age=IdentityManager.now()-issued;if(age<0||age>120_000L)return false;
            long session=owner(app);if(session<0)return false;Network network=network(app);if(network==null)return false;
            ComputeNodeStore store=new ComputeNodeStore(app);long revision=store.revision();
            boolean enabled=store.loadActive().stream().anyMatch(n->sameNode(node,n));
            FamilyVault.Data data=new FamilyVault(app).read();boolean profile=sameCredential(credential,data.credentials.get(node.id));
            return binding.current(node.id,node.endpoint,session,revision,data.revision,network,enabled&&store.revision()==revision,profile)
                    &&owner(app)==session&&network.equals(network(app));
        }catch(RuntimeException revoked){return false;}
    }
}
