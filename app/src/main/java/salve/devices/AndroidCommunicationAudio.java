package salve.devices;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioDeviceCallback;
import android.os.Handler;
import android.os.Looper;
import android.media.AudioManager;
import android.os.Build;
import salve.core.voice.CommunicationAudioSession;

/** Android's public per-session communication routing APIs. No Samsung private setting or reflection. */
public final class AndroidCommunicationAudio {
    private AndroidCommunicationAudio(){}
    public static CommunicationAudioSession.Port port(Context context) {
        if(context==null)return null;
        final AudioManager audio;
        try{audio=context.getSystemService(AudioManager.class);}catch(RuntimeException unavailable){return null;}
        if(audio==null)return null;
        return new CommunicationAudioSession.Port() {
            @Override public int mode(){return audio.getMode();}
            @Override public void requestMode(int mode){audio.setMode(mode);}
            @Override public int[] outputTypes() {
                AudioDeviceInfo[] devices=audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
                int[] types=new int[devices.length];
                for(int i=0;i<types.length;i++)types[i]=devices[i].getType();
                return types;
            }
            @Override public int communicationType() {
                if(Build.VERSION.SDK_INT>=31) {
                    AudioDeviceInfo routed=audio.getCommunicationDevice();
                    return routed==null?CommunicationAudioSession.UNKNOWN:routed.getType();
                }
                // Speakerphone getter is a request flag on older Android, not a confirmed routed device.
                return CommunicationAudioSession.UNKNOWN;
            }
            @Override public CommunicationAudioSession.Route[] communicationDevices() {
                if(Build.VERSION.SDK_INT<31)return null;
                java.util.List<AudioDeviceInfo> available=audio.getAvailableCommunicationDevices();
                CommunicationAudioSession.Route[] devices=new CommunicationAudioSession.Route[available.size()];
                for(int i=0;i<devices.length;i++) {
                    AudioDeviceInfo d=available.get(i);
                    devices[i]=new CommunicationAudioSession.Route(d.getId(),d.getType());
                }
                return devices;
            }
            @Override public int communicationDeviceId() {
                if(Build.VERSION.SDK_INT<31)return CommunicationAudioSession.UNKNOWN;
                AudioDeviceInfo d=audio.getCommunicationDevice();
                return d==null?CommunicationAudioSession.UNKNOWN:d.getId();
            }
            @Override public boolean requestCommunicationDevice(CommunicationAudioSession.Route route) {
                if(Build.VERSION.SDK_INT<31 || !CommunicationAudioSession.externalCommunicationType(route.type))return false;
                // Device may have disappeared between selecting and requesting; revalidate exact ID/type.
                for(AudioDeviceInfo d:audio.getAvailableCommunicationDevices())
                    if(d.getId()==route.id && d.getType()==route.type)return audio.setCommunicationDevice(d);
                return false;
            }
            @Override public AutoCloseable watchRoutes(Runnable changed) {
                Handler handler=new Handler(Looper.getMainLooper());
                AudioDeviceCallback devices=new AudioDeviceCallback() {
                    @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added){changed.run();}
                    @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed){changed.run();}
                };
                audio.registerAudioDeviceCallback(devices,handler);
                if(Build.VERSION.SDK_INT<31)return () -> audio.unregisterAudioDeviceCallback(devices);
                AudioManager.OnCommunicationDeviceChangedListener route=device->changed.run();
                try { audio.addOnCommunicationDeviceChangedListener(context.getMainExecutor(),route); }
                catch(RuntimeException denied){audio.unregisterAudioDeviceCallback(devices);throw denied;}
                return () -> {try {audio.removeOnCommunicationDeviceChangedListener(route);}
                    finally {audio.unregisterAudioDeviceCallback(devices);}};
            }
            @Override public int requestSpeaker() {
                // Recheck immediately, before changing the route, in case headphones were connected.
                if(!CommunicationAudioSession.canSelectBuiltInSpeaker(outputTypes()))return -1;
                if(Build.VERSION.SDK_INT>=31) {
                    if(communicationType()==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)return 0;
                    for(AudioDeviceInfo d:audio.getAvailableCommunicationDevices())
                        if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                            return audio.setCommunicationDevice(d)?1:-1;
                    return -1;
                }
                if(audio.isSpeakerphoneOn())return 0;
                audio.setSpeakerphoneOn(true);
                return 1;
            }
            @Override public void releaseSpeaker() {
                if(Build.VERSION.SDK_INT>=31)audio.clearCommunicationDevice();
                else audio.setSpeakerphoneOn(false);
            }
        };
    }
}
