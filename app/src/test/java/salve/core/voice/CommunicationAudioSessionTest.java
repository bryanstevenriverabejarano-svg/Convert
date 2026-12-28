package salve.core.voice;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class CommunicationAudioSessionTest {
    private static class Fake implements CommunicationAudioSession.Port {
        int mode=0,type=1,speakerResult=1;
        int[] outputs={1,2};
        boolean denyMode,denyRelease,modeDelayed,denySpeaker,denyOutputs;
        final List<String> events=new ArrayList<>();
        public int mode(){return mode;}
        public void requestMode(int m){
            events.add("mode:"+m);
            if(denyMode || (m==0&&denyRelease))throw new SecurityException();
            if(!modeDelayed || m==0)mode=m;
        }
        public int[] outputTypes(){if(denyOutputs)throw new SecurityException();return outputs;}
        public int communicationType(){return type;}
        public int requestSpeaker(){
            events.add("speaker");
            if(denySpeaker)throw new SecurityException();
            if(speakerResult>=0)type=2;
            return speakerResult;
        }
        public void releaseSpeaker(){events.add("clear-speaker");type=1;}
    }
    @Test public void preserveRouteAndReleaseOnlyOurMode() {
        Fake f=new Fake();
        CommunicationAudioSession scope=CommunicationAudioSession.enter(f,false);
        assertTrue(scope.requested());assertTrue(scope.effective());
        assertTrue(scope.summary(15).contains("entrada real: micrófono integrado"));
        assertTrue(scope.summary(15).contains("salida de comunicación: auricular interno"));
        scope.close();scope.close();
        assertEquals(Arrays.asList("mode:3","mode:0"),f.events);
        assertTrue(scope.cleanupSummary().contains("modo al salir: NORMAL"));
    }
    @Test public void explicitSpeakerRequestOwnedAndRestoredBeforeMode() {
        Fake f=new Fake();
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,true)){
            assertTrue(scope.effective());
            assertTrue(scope.summary(15).contains("salida de comunicación: altavoz interno"));
            assertTrue(scope.summary(15).contains("altavoz temporal solicitado"));
        }
        assertEquals(Arrays.asList("mode:3","speaker","clear-speaker","mode:0"),f.events);
    }
    @Test public void externalOrUnknownRoutesNeverForceSpeaker() {
        for(int external:new int[]{0,3,4,7,8,11,12,22,23,26,27,30,99}){
            Fake f=new Fake(); f.outputs=new int[]{1,2,external};
            try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,true)){
                assertTrue(scope.requested());assertFalse(scope.speakerRejected());
                assertTrue(scope.summary(15).contains("ruta externa"));
            }
            assertEquals(Arrays.asList("mode:3","mode:0"),f.events);
        }
        assertFalse(CommunicationAudioSession.canSelectBuiltInSpeaker(null));
        assertFalse(CommunicationAudioSession.canSelectBuiltInSpeaker(new int[0]));
    }
    @Test public void neverAdoptOrClearOtherCallsAndUnknownMode() {
        for(int mode:new int[]{-1,1,2,3,4,5,6}) {
            Fake f=new Fake();f.mode=mode;
            try(CommunicationAudioSession refused=CommunicationAudioSession.enter(f,true)){
                assertFalse(refused.requested());assertFalse(refused.effective());
            }
            assertTrue(f.events.isEmpty());
            assertEquals(mode,f.mode);
        }
    }
    @Test public void delayedModeAndRejectedSpeakerAreNotReportedAsEffective() {
        Fake f=new Fake(); f.modeDelayed=true; f.denySpeaker=true;
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,true)){
            assertTrue(scope.requested());assertFalse(scope.effective());assertTrue(scope.speakerRejected());
            assertTrue(scope.summary(-1).contains("modo efectivo: NORMAL"));
            assertTrue(scope.summary(-1).contains("entrada real: no confirmado"));
        }
        assertEquals(Arrays.asList("mode:3","speaker","mode:0"),f.events);
    }
    @Test public void otherLeaseCannotBeCanceledByASecondSession() {
        Fake f=new Fake(),second=new Fake();
        try(CommunicationAudioSession first=CommunicationAudioSession.enter(f,false)){
            try(CommunicationAudioSession refused=CommunicationAudioSession.enter(second,true)){
                assertFalse(refused.requested());assertTrue(refused.occupied());
            }
            assertTrue(first.effective());assertTrue(second.events.isEmpty());
        }
        assertEquals(Arrays.asList("mode:3","mode:0"),f.events);
    }
    @Test public void alreadySpeakerNotClearedAndPermissionDenialNotOwned() {
        Fake existing=new Fake();existing.type=2;existing.speakerResult=0;
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(existing,true)){
            assertTrue(scope.requested());
        }
        assertEquals(Arrays.asList("mode:3","speaker","mode:0"),existing.events);
        Fake denied=new Fake();denied.denyMode=true;
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(denied,true)){
            assertFalse(scope.requested());
        }
        assertEquals(Arrays.asList("mode:3"),denied.events);
    }
    @Test public void newlyConnectedBluetoothWithdrawsOwnedSpeakerOnce() {
        Fake f=new Fake();
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,true)){
            f.outputs=new int[]{1,2,8};
            scope.recheckOutput();scope.recheckOutput();
            assertTrue(scope.summary(15).contains("altavoz liberado"));
        }
        assertEquals(Arrays.asList("mode:3","speaker","clear-speaker","mode:0"),f.events);
    }
    @Test public void lostRouteVisibilityWithdrawsOwnedSpeaker() {
        Fake f=new Fake();
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,true)){
            f.denyOutputs=true;scope.recheckOutput();
            assertTrue(scope.summary(-1).contains("altavoz liberado"));
        }
        assertEquals(Arrays.asList("mode:3","speaker","clear-speaker","mode:0"),f.events);
    }
    @Test public void speakerDefaultRechecksHeadphoneConnectAndDisconnectWithoutRepeats() {
        Fake f=new Fake(); f.outputs=new int[]{1,2,26};
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,true)){
            scope.recheckOutput();assertEquals(Arrays.asList("mode:3"),f.events);
            f.outputs=new int[]{1,2};scope.recheckOutput();scope.recheckOutput();
            assertEquals(Arrays.asList("mode:3","speaker"),f.events);
            f.outputs=new int[]{1,2,22};scope.recheckOutput();scope.recheckOutput();
            assertEquals(Arrays.asList("mode:3","speaker","clear-speaker"),f.events);
            f.outputs=new int[]{1,2};scope.recheckOutput();
            assertEquals(Arrays.asList("mode:3","speaker","clear-speaker","speaker"),f.events);
        }
        assertEquals(Arrays.asList("mode:3","speaker","clear-speaker","speaker","clear-speaker","mode:0"),f.events);
    }
    @Test public void preserveRouteNeverSelectsSpeakerEvenAfterDeviceChanges() {
        Fake f=new Fake();f.outputs=new int[]{1,2,7};
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,false)){
            f.outputs=new int[]{1,2};scope.recheckOutput();scope.recheckOutput();
        }
        assertEquals(Arrays.asList("mode:3","mode:0"),f.events);
    }
    @Test public void speakerDenialDoesNotRetryWithoutOutputChange() {
        Fake f=new Fake();f.denySpeaker=true;
        try(CommunicationAudioSession scope=CommunicationAudioSession.enter(f,true)){
            assertTrue(scope.requested());scope.recheckOutput();scope.recheckOutput();
            assertTrue(scope.speakerRejected());
        }
        assertEquals(Arrays.asList("mode:3","speaker","mode:0"),f.events);
    }
    @Test public void actualCallInterruptsCaptureAndCleanupDoesNotPromiseNormal() {
        Fake f=new Fake();
        CommunicationAudioSession scope=CommunicationAudioSession.enter(f,false);
        f.mode=2;
        assertFalse(scope.captureModeSafe());
        f.denyRelease=true;
        scope.close();
        assertTrue(scope.cleanupSummary().contains("no confirmada"));
        assertTrue(scope.cleanupSummary().contains("IN_CALL"));
    }
    private static final class ExternalFake extends Fake {
        CommunicationAudioSession.Route[] available;
        int effectiveId=1;
        boolean acceptExternal=true;
        Runnable callback;
        @Override public CommunicationAudioSession.Route[] communicationDevices(){return available;}
        @Override public int communicationDeviceId(){return effectiveId;}
        @Override public boolean requestCommunicationDevice(CommunicationAudioSession.Route route){
            events.add("external:"+route.type);return acceptExternal;
        }
        @Override public AutoCloseable watchRoutes(Runnable changed){
            events.add("observe");callback=changed;return ()->{events.add("unobserve");callback=null;};
        }
    }
    private static CommunicationAudioSession.Route route(int id,int type){return new CommunicationAudioSession.Route(id,type);}
    @Test public void singleScoIsExplicitlyRequestedEvenWhenDefaultIsEarpieceAndRetainsUntilClose(){
        ExternalFake f=new ExternalFake();f.outputs=new int[]{1,2,7,8};f.available=new CommunicationAudioSession.Route[]{route(1,1),route(2,2),route(123,7)};
        try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,true)){
            assertEquals(1,session.outputType()); // accepted request is not yet a confirmed route
            assertTrue(session.summary(-1).contains("Bluetooth SCO"));
            assertFalse(session.summary(-1).contains("123"));
            session.observeRoutes(session::recheckOutput);
            f.callback.run();session.recheckOutput();
            f.type=7;f.effectiveId=123;f.callback.run();
            assertEquals(7,session.outputType());
            f.mode=0;assertFalse(session.effective());assertTrue(session.callAudioRequested());
            session.recheckOutput();
        }
        assertEquals(Arrays.asList("mode:3","external:7","observe","unobserve","clear-speaker","mode:0"),f.events);
    }
    @Test public void ambiguousExternalDoesNotChooseOrForceSpeakerEvenWithStaleOutputInventory(){
        ExternalFake f=new ExternalFake();f.available=new CommunicationAudioSession.Route[]{route(100,7),route(101,26)};
        try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,true)){
            assertTrue(session.requested());session.recheckOutput();
            assertTrue(session.summary(-1).contains("ruta externa"));
            // Android may already have selected one of the connected endpoints: preserve it.
            f.effectiveId=101;f.type=26;session.recheckOutput();assertEquals(26,session.outputType());
        }
        assertEquals(Arrays.asList("mode:3","mode:0"),f.events);
    }
    @Test public void mediaOnlyA2dpCannotBeSelectedAsCommunicationDevice(){
        ExternalFake f=new ExternalFake();f.outputs=new int[]{1,2,8};f.available=new CommunicationAudioSession.Route[]{route(1,1),route(2,2),route(10,8)};
        try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,true)){session.recheckOutput();}
        assertEquals(Arrays.asList("mode:3","mode:0"),f.events);
        assertNull(CommunicationAudioSession.chooseExternal(f.available,10));
    }
    @Test public void disconnectReleasesOwnedExternalThenSelectsSpeakerOnlyWhenInternalAndReconnectReleasesIt(){
        ExternalFake f=new ExternalFake();f.outputs=new int[]{1,2,26};f.available=new CommunicationAudioSession.Route[]{route(10,26)};
        try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,true)){
            f.available=new CommunicationAudioSession.Route[]{route(1,1),route(2,2)};f.outputs=new int[]{1,2};
            session.recheckOutput();session.recheckOutput();
            f.available=new CommunicationAudioSession.Route[]{route(10,26)};f.outputs=new int[]{1,2,26};
            session.recheckOutput();session.recheckOutput();
        }
        assertEquals(Arrays.asList("mode:3","external:26","clear-speaker","speaker","clear-speaker","external:26","clear-speaker","mode:0"),f.events);
    }
    @Test public void rejectedExternalIsNotRetriedContinuouslyAndNeverClaimsOwnership(){
        ExternalFake f=new ExternalFake();f.acceptExternal=false;f.outputs=new int[]{1,2,22};f.available=new CommunicationAudioSession.Route[]{route(10,22)};
        try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,true)){
            session.recheckOutput();session.recheckOutput();assertTrue(session.summary(-1).contains("ruta externa rechazada"));
        }
        assertEquals(Arrays.asList("mode:3","external:22","mode:0"),f.events);
    }
    @Test public void existingExternalAndPreserveModeNeverClaimRoute(){
        for(boolean explicit:new boolean[]{true,false}){
            ExternalFake f=new ExternalFake();f.outputs=new int[]{1,2,3};f.available=new CommunicationAudioSession.Route[]{route(33,3)};f.type=3;f.effectiveId=33;
            try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,explicit)){session.recheckOutput();assertEquals(3,session.outputType());}
            assertEquals(Arrays.asList("mode:3","mode:0"),f.events);
        }
    }
    @Test public void anotherCallNeitherSelectsNewDeviceNorLeavesCallAudioFlagOn(){
        ExternalFake f=new ExternalFake();f.outputs=new int[]{1,2,7};f.available=new CommunicationAudioSession.Route[]{route(10,7)};
        try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,true)){
            f.mode=2;f.available=new CommunicationAudioSession.Route[]{route(12,26)};session.recheckOutput();
            assertFalse(session.callAudioRequested());assertEquals(Arrays.asList("mode:3","external:7"),f.events);
        }
    }
    @Test public void transientUnknownInventoryDoesNotRedirectOwnedExternalToSpeaker(){
        ExternalFake f=new ExternalFake();f.outputs=new int[]{1,2,7};f.available=new CommunicationAudioSession.Route[]{route(10,7)};
        try(CommunicationAudioSession session=CommunicationAudioSession.enter(f,true)){
            f.available=null;f.outputs=new int[]{1,2};session.recheckOutput();session.recheckOutput();
            assertTrue(session.summary(-1).contains("petición propia conservada"));
            assertEquals(Arrays.asList("mode:3","external:7"),f.events);
        }
        assertEquals(Arrays.asList("mode:3","external:7","clear-speaker","mode:0"),f.events);
    }
}
