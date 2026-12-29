package salve.core;

import java.util.*;

/** Hash contract for externally staged, private benchmark artifacts. No binary is shipped or fetched by Salve. */
final class EmbeddingNpuArtifacts {
    private EmbeddingNpuArtifacts() {}
    static final String DIRECTORY="qualcomm-2.50-private";
    static final String MODEL="embeddinggemma-2-text-270m_Qualcomm_SM8650.litertlm";
    static final long MODEL_BYTES=207798272L;
    static final String MODEL_SHA="7dabcb17eed982d6de4435aaf29cc56147a627f6ab20a1e37aadd7af5399457b";
    static final String MULTIMODAL_MODEL="embeddinggemma-2-740m_Qualcomm_SM8650.litertlm";
    static final long MULTIMODAL_BYTES=562659328L;
    static final String MULTIMODAL_SHA="3b8a18c6d043b8132c4eda45611296e1ae455ada82cda8b591ec0ca141e041c5";
    static boolean supportsSoc(String soc){return soc!=null&&(soc.equalsIgnoreCase("SM8650")||soc.toUpperCase(Locale.ROOT).startsWith("SM8650-"));}
    static final class Artifact {
        final String name,sha;final long bytes;
        Artifact(String name,long bytes,String sha){this.name=name;this.bytes=bytes;this.sha=sha;}
    }
    static final List<Artifact> FILES=Collections.unmodifiableList(Arrays.asList(
      new Artifact("libLiteRtDispatch_Qualcomm.so",445712,"22e2d581555617c4a4dabc46ed74833829816e9cd13a0eea27dd4d2178049751"),
      new Artifact("libQnnHtp.so",3979248,"30e2981965e687d71626c91397867da81247c639e598f49fa5d139cbb21255d0"),
      new Artifact("libQnnHtpPrepare.so",85026392,"9290ee987dbc8f6924574dd23fff1f109f2f153889035af7b34e41acfdd7e0b8"),
      new Artifact("libQnnSystem.so",4068296,"ca9e5429c77380e1c3f5a401f00288915ec2f6cc478979bafd57c665391d432f"),
      new Artifact("libQnnHtpV75Skel.so",18693300,"3e9774b74769915b4f54364f8fc25887b3439561a970dca57c9f4dc9612b38af"),
      new Artifact("libQnnHtpV75Stub.so",791696,"eca06fdf5bba9d9a291eae6d53ca46c7432e57be6c8e0565a628f2acc353b0a1"),
      new Artifact("LiteRT_LICENSE",13575,"71c6915d04265772a0339bed47276942c678b45cc01534210ebe6984fd1aec65"),
      new Artifact("LiteRT_NOTICE.txt",60171,"beaab45693de795de1b3a356a36d94623b40f49f6a618ca0653235bbcda4070b"),
      new Artifact("QNN_LICENSE.pdf",147577,"ec1dccfdcba5c6e64126e84199b8362bf4999107bfa567ebe831dbb4c461692b"),
      new Artifact("QNN_NOTICE.txt",130445,"0c5e8aad3506d0ab881cabaf0dae8de64e1784dc1ee6c873caf24a78fbf01924")
    ));
}
