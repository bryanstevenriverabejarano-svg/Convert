package salve.core.devicecontrol;
import org.junit.Test;
import static org.junit.Assert.*;
public class PanelProposalGateTest {
    @Test public void permissionResultAfterStopCannotResume(){
        PanelProposalGate gate=new PanelProposalGate();PanelProposalGate.Proposal p=gate.begin(1,100,"contacts");
        gate.clear();assertFalse(gate.consume(p,1,120,"contacts",true));
    }
    @Test public void changedOwnerOrExpiredProposalFailsClosed(){
        PanelProposalGate gate=new PanelProposalGate();PanelProposalGate.Proposal old=gate.begin(1,100,"draft");
        assertFalse(gate.consume(old,2,120,"draft",true));
        PanelProposalGate.Proposal late=gate.begin(2,100,"dial");assertFalse(gate.consume(late,2,60101,"dial",true));
        PanelProposalGate.Proposal hidden=gate.begin(2,100,"dial");assertFalse(gate.consume(hidden,2,110,"dial",false));
    }
    @Test public void wrongPurposeOrReplacedProposalCannotAuthorizeAnotherAction(){
        PanelProposalGate gate=new PanelProposalGate();PanelProposalGate.Proposal old=gate.begin(1,10,"contacts");
        PanelProposalGate.Proposal newer=gate.begin(1,20,"draft");assertFalse(gate.consume(old,1,21,"contacts",true));
        assertFalse(gate.consume(newer,1,21,"dial",true));assertFalse(gate.consume(newer,1,21,"draft",true));
    }
    @Test public void approvedDraftConsumedOnceAndCancellationDoesNotAffectReplacement(){
        PanelProposalGate gate=new PanelProposalGate();PanelProposalGate.Proposal old=gate.begin(1,10,"draft");
        PanelProposalGate.Proposal fresh=gate.begin(1,20,"draft");gate.cancel(old);
        assertTrue(gate.consume(fresh,1,21,"draft",true));assertFalse(gate.consume(fresh,1,22,"draft",true));
    }
}
