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
    }
    private static CommunicationAudioSession owner;
    private final Port port;
    private final int before;
    private boolean requested,speakerOwned,closed,occupied;
    private String modeRequest="no solicitado",routeRequest="ruta conservada";
    private String cleanup="no era propietaria de una solicitud";

    private CommunicationAudioSession(Port port) {
        this.port=port;before=readMode(port);
    }
    public static synchronized CommunicationAudioSession enter(Port port,boolean explicitSpeaker) {
        CommunicationAudioSession session=new CommunicationAudioSession(port);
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
            if(explicitSpeaker) {
                try {
                    if(!canSelectBuiltInSpeaker(port.outputTypes()))
                        session.routeRequest="ruta externa o no comprobada; altavoz no solicitado";
                    else {
                        int route=port.requestSpeaker();
                        session.speakerOwned=route==1;
                        session.routeRequest=route==1?"altavoz temporal solicitado":route==0?"altavoz ya activo":"altavoz rechazado";
                    }
                } catch(RuntimeException denied) { session.routeRequest="altavoz rechazado"; }
            }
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
    /** If a new external route appears, withdraw our temporary speaker request instead of competing with it. */
    public void recheckOutput() {
        synchronized(CommunicationAudioSession.class) {
            if(owner!=this || !requested() || !speakerOwned)return;
            boolean keepSpeaker=false;
            try { keepSpeaker=canSelectBuiltInSpeaker(port.outputTypes()); }
            catch(RuntimeException unknown) { /* cannot confirm an internal-only route */ }
            if(!keepSpeaker) {
                try {
                    port.releaseSpeaker();speakerOwned=false;
                    routeRequest="altavoz liberado al aparecer ruta externa o no comprobada";
                } catch(RuntimeException denied){routeRequest="liberación de altavoz pendiente";}
            }
        }
    }
    public int currentMode(){return readMode(port);}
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
            try { if(speakerOwned)port.releaseSpeaker(); }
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
