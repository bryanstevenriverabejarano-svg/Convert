package salve.core.voice;

/** Process-owned, temporary Android communication request. No persistent audio settings. */
public final class CommunicationAudioSession implements AutoCloseable {
    public static final int UNKNOWN=-1,NORMAL=0,COMMUNICATION=3;
    public interface Port {
        int mode();
        void requestMode(int mode);
        int[] outputTypes();
        int communicationType();
        /** 1 = own request, 0 = already speaker, -1 = rejected. */
        int requestSpeaker();
        void releaseSpeaker();
        /** Only Android-reported communication devices, not arbitrary media outputs. */
        default Route[] communicationDevices(){return null;}
        default int communicationDeviceId(){return UNKNOWN;}
        default boolean requestCommunicationDevice(Route route){return false;}
        default AutoCloseable watchRoutes(Runnable changed){return () -> {};}
    }
    /** Android's temporary device ID stays in memory; no names, addresses or IDs in receipts. */
    public static final class Route {
        public final int id,type;
        public Route(int id,int type){this.id=id;this.type=type;}
    }
    private static CommunicationAudioSession owner;
    private final Port port;
    private final int before;
    private volatile boolean requested,speakerOwned,closed,occupied;
    private final boolean speakerPreferred;
    private Boolean lastSpeakerEligible;
    private int ownedExternalId=UNKNOWN;
    private int lastExternalAttempt=UNKNOWN;
    private AutoCloseable routeObserver;
    private String modeRequest="no solicitado";
    private volatile String routeRequest="ruta conservada";
    private String cleanup="no era propietaria de una solicitud";

    private CommunicationAudioSession(Port port,boolean explicitSpeaker) {
        this.port=port;before=readMode(port);speakerPreferred=explicitSpeaker;
    }
    public static synchronized CommunicationAudioSession enter(Port port,boolean explicitSpeaker) {
        CommunicationAudioSession session=new CommunicationAudioSession(port,explicitSpeaker);
        if(port==null || session.before!=NORMAL || owner!=null) {
            session.occupied=owner!=null || (session.before!=NORMAL && session.before!=UNKNOWN);
            session.modeRequest="no solicitado: modo ocupado o no comprobado";
            return session;
        }
        try {
            port.requestMode(COMMUNICATION);
            session.requested=true;
            owner=session;
            session.modeRequest="solicitado";
            if(explicitSpeaker) session.updateSpeaker();
        } catch(RuntimeException refused) { session.modeRequest="solicitud rechazada"; }
        return session;
    }
    /** Only known built-in/virtual audio ports may permit a speaker request. Unknown and external routes are preserved. */
    public static boolean canSelectBuiltInSpeaker(int[] outputTypes) {
        if(outputTypes==null || outputTypes.length==0)return false;
        boolean builtIn=false;
        for(int type:outputTypes) {
            if(type==1 || type==2 || type==24)builtIn=true;
            else if(type!=18 && type!=28)return false; // telephony and echo reference are virtual, not external speakers
        }
        return builtIn;
    }
    public boolean requested(){return requested && !closed;}
    public boolean occupied(){return occupied;}
    public boolean effective(){return requested() && readMode(port)==COMMUNICATION;}
    public boolean speakerRejected(){return "altavoz rechazado".equals(routeRequest);}
    /** Re-evaluate only our own temporary request. External or unknown outputs always win.
     * A later return to internal-only output may re-select the user's chosen speaker default. */
    public void recheckOutput() {
        synchronized(CommunicationAudioSession.class) {
            if(owner!=this || !requested() || !speakerPreferred)return;
            updateSpeaker();
        }
    }
    /** Listen to Android route changes in addition to the existing bounded turn/poll checks. */
    public void observeRoutes(Runnable changed) {
        synchronized(CommunicationAudioSession.class) {
            if(owner!=this || !requested() || routeObserver!=null)return;
            try { routeObserver=port.watchRoutes(changed); } catch(RuntimeException ignored) { }
        }
    }
    public static boolean externalCommunicationType(int type) {
        return type==3 || type==4 || type==7 || type==11 || type==12 || type==22
                || type==23 || type==26 || type==27;
    }
    /** Preserve an effective external route; otherwise only a single compatible candidate wins.
     * A2DP-only and ambiguous peripherals are never forced into a call. */
    public static Route chooseExternal(Route[] devices,int effectiveId) {
        if(devices==null)return null;
        Route only=null;
        int count=0;
        for(Route d:devices)if(d!=null && externalCommunicationType(d.type)) {
            if(d.id==effectiveId)return d;
            only=d;count++;
        }
        return count==1?only:null;
    }
    private static boolean containsRoute(Route[] devices,int id) {
        if(devices!=null)for(Route d:devices)if(d!=null && d.id==id && externalCommunicationType(d.type))return true;
        return false;
    }
    /** Recheck mode and actual available devices before choosing. Requests stay scoped to this lease. */
    private void updateSpeaker() {
        if(!captureModeSafe())return; // do not touch another active call
        Route[] available=null;
        int effectiveId=UNKNOWN;
        try { available=port.communicationDevices();effectiveId=port.communicationDeviceId(); }
        catch(RuntimeException unknown) { available=null; }
        if(ownedExternalId!=UNKNOWN) {
            if(available==null){routeRequest="ruta externa no comprobada; petición propia conservada";return;}
            if(containsRoute(available,ownedExternalId)) {
                // Android may report an internal route temporarily while SCO is establishing or idle.
                // If Android/user selects a different effective external route, leave that route alone.
                if(effectiveId!=ownedExternalId && containsRoute(available,effectiveId)) {
                    try {port.releaseSpeaker();ownedExternalId=UNKNOWN;lastExternalAttempt=effectiveId;}
                    catch(RuntimeException denied){routeRequest="liberación de ruta externa pendiente";return;}
                    routeRequest="ruta externa efectiva conservada";
                } else return;
            } else {
                try {port.releaseSpeaker();ownedExternalId=UNKNOWN;lastExternalAttempt=UNKNOWN;}
                catch(RuntimeException denied){routeRequest="liberación de ruta externa pendiente";return;}
            }
        }
        Route external=chooseExternal(available,effectiveId);
        if(external!=null) {
            lastSpeakerEligible=false;
            if(speakerOwned) {
                try {port.releaseSpeaker();speakerOwned=false;}
                catch(RuntimeException denied){routeRequest="liberación de altavoz pendiente";return;}
            }
            // If already routed externally leave the system/user's choice, without claiming ownership.
            if(external.id==effectiveId) {routeRequest="ruta externa efectiva conservada";return;}
            if(lastExternalAttempt==external.id)return;
            lastExternalAttempt=external.id;
            try {
                if(port.requestCommunicationDevice(external)) {
                    ownedExternalId=external.id;
                    routeRequest="ruta externa temporal solicitada: "+deviceTypeName(external.type);
                } else routeRequest="ruta externa rechazada: "+deviceTypeName(external.type);
            } catch(RuntimeException denied) {routeRequest="ruta externa rechazada";}
            return;
        }
        // Connection/topology changed: a later return of a unique candidate may try once again.
        lastExternalAttempt=UNKNOWN;
        boolean eligible=false;
        boolean ambiguousExternal=false;
        if(available!=null)for(Route d:available)if(d!=null && externalCommunicationType(d.type))ambiguousExternal=true;
        try { eligible=!ambiguousExternal && captureModeSafe() && canSelectBuiltInSpeaker(port.outputTypes()); }
        catch(RuntimeException unknown) { /* cannot confirm an internal-only route */ }
        if(!eligible) {
            boolean changed=!Boolean.FALSE.equals(lastSpeakerEligible);
            lastSpeakerEligible=false;
            if(speakerOwned) {
                try {
                    port.releaseSpeaker();speakerOwned=false;
                    routeRequest="altavoz liberado al aparecer ruta externa o no comprobada";
                } catch(RuntimeException denied){routeRequest="liberación de altavoz pendiente";}
            } else if(changed) routeRequest="ruta externa o no comprobada; altavoz no solicitado";
            return;
        }
        // Avoid repeated Android route changes while the set of connected outputs is unchanged.
        if(Boolean.TRUE.equals(lastSpeakerEligible))return;
        lastSpeakerEligible=true;
        if(speakerOwned){routeRequest="altavoz temporal conservado";return;}
        try {
            int route=port.requestSpeaker();
            speakerOwned=route==1 || (speakerOwned && route==0);
            routeRequest=route==1?"altavoz temporal solicitado":route==0?"altavoz ya activo":"altavoz rechazado";
        } catch(RuntimeException denied){routeRequest="altavoz rechazado";}
    }
    public int currentMode(){return readMode(port);}
    /** The request may survive an effective NORMAL interval while both PCM and TTS are idle. */
    public boolean callAudioRequested(){return requested() && captureModeSafe();}
    public int outputType(){return communicationType(port);}
    public boolean captureModeSafe(){int mode=currentMode();return mode==NORMAL || mode==COMMUNICATION;}
    public static int readMode(Port port) {
        try{return port==null?UNKNOWN:port.mode();}catch(RuntimeException unavailable){return UNKNOWN;}
    }
    public static String modeName(int mode) {
        switch(mode) {
            case NORMAL:return "NORMAL";
            case 1:return "RINGTONE";
            case 2:return "IN_CALL";
            case COMMUNICATION:return "IN_COMMUNICATION";
            case UNKNOWN:return "no confirmado";
            default:return "otro modo ("+mode+")";
        }
    }
    public static String deviceTypeName(int type) {
        switch(type) {
            case 1:return "auricular interno";
            case 2:case 24:return "altavoz interno";
            case 3:return "auriculares con micrófono";
            case 4:return "auriculares con cable";
            case 7:return "Bluetooth SCO";
            case 8:return "Bluetooth A2DP";
            case 11:case 12:case 22:return "USB";
            case 15:return "micrófono integrado";
            case 23:return "audífono";
            case 26:return "Bluetooth LE auriculares";
            case 27:return "Bluetooth LE altavoz";
            case 30:return "Bluetooth LE difusión";
            case UNKNOWN:case 0:return "no confirmado";
            default:return "tipo "+type;
        }
    }
    public static int communicationType(Port port) {
        try{return port==null?UNKNOWN:port.communicationType();}catch(RuntimeException unavailable){return UNKNOWN;}
    }
    public String summary(int inputType) {
        return "Modo previo: "+modeName(before)+"; petición de comunicación: "+modeRequest
                +"; modo efectivo: "+modeName(currentMode())+"; entrada real: "+deviceTypeName(inputType)
                +"; salida de comunicación: "+deviceTypeName(communicationType(port))+"; "+routeRequest+".";
    }
    public String cleanupSummary(){return cleanup+"; modo al salir: "+modeName(currentMode())+".";}

    @Override public void close() {
        synchronized(CommunicationAudioSession.class) {
            if(closed)return;
            closed=true;
            if(owner!=this || !requested)return;
            boolean routingOk=true,modeOk=true;
            if(routeObserver!=null)try {routeObserver.close();}catch(Exception ignored){}
            try { if(speakerOwned || ownedExternalId!=UNKNOWN)port.releaseSpeaker(); }
            catch(RuntimeException denied){routingOk=false;}
            finally {
                // Android clears our process's own request; never adopt or restore another app's mode.
                try { port.requestMode(NORMAL); } catch(RuntimeException denied){modeOk=false;}
                owner=null;
            }
            cleanup="Liberación de solicitudes propias: "+(routingOk&&modeOk?"realizada":"no confirmada");
        }
    }
}
