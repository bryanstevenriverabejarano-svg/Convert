package salve.core.memory;

import java.time.LocalDate;
import salve.core.voice.AudioProjectorPolicy;
import salve.core.voice.EarMode;

/** A structured perception is not a trusted instruction. Only a source-receipted map command
 * can be offered for explicit confirmation; this class never applies it. */
public final class MapEarCommandAdmission {
    private MapEarCommandAdmission() {}
    public static final class Proposal {
        public final MemoryExplorerQuery.Command command;
        public final String heard, backend;
        private Proposal(MemoryExplorerQuery.Command command, String heard, String backend) {
            this.command = command; this.heard = heard; this.backend = backend;
        }
    }

    public static Proposal propose(EarMode.Heard heard, LocalDate today) {
        if (heard == null || today == null || heard.speechPresence == null
                || !heard.speechPresence.allowsSpeech() || !heard.dispatchable()) return null;
        String expected = "NPU Hexagon; " + AudioProjectorPolicy.BF16_RECEIPT + "; proyector ";
        String route;
        if ((expected + "OpenCL Adreno").equals(heard.receipt)) route = "NPU Hexagon (texto) · BF16 Adreno (audio)";
        else if ((expected + "CPU").equals(heard.receipt)) route = "NPU Hexagon (texto) · BF16 CPU (audio)";
        else return null;
        MemoryExplorerQuery.Command command = MemoryExplorerQuery.command(heard.text, today);
        return command == null ? null : new Proposal(command, heard.text, route);
    }
}
