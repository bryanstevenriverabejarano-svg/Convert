package salve.devices;

import android.content.Context;
import android.media.AudioDeviceInfo;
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
