package salve.core.reports;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable draft contract, not a media reader or export permission. */
final class ReportVisualDraft {
    static final int MAX_IMAGES=6, MAX_BYTES=2*1024*1024, MAX_TOTAL=6*1024*1024, MAX_SIDE=2048;
    enum Kind { PHOTO, DRAWING, CHART }
    static final class Visual {
        final Kind kind;
        final String caption, source, author, license, sha256;
        final int width, height;
        private final byte[] png;
        private Visual(Kind kind, byte[] png, int width, int height, String caption, String source, String author, String license) {
            if(kind==null||png==null||png.length<33||png.length>MAX_BYTES||width<1||height<1||width>MAX_SIDE||height>MAX_SIDE) throw new IllegalArgumentException("visual limits");
            this.png=png.clone();
            // The producer must supply a freshly decoded/re-encoded PNG, not a remote/path reference.
            if(!isPngHeader(this.png,width,height)) throw new IllegalArgumentException("PNG dimensions mismatch");
            this.kind=kind;this.width=width;this.height=height;
            this.caption=label(caption);this.source=label(source);this.author=label(author);this.license=label(license);
            this.sha256=hash(this.png);
        }
        byte[] copyPng() { return png.clone(); }
        int size() { return png.length; }
    }
    private final List<Visual> visuals;
    private ReportVisualDraft(List<Visual> visuals) { this.visuals=visuals; }
    // Must be called only by local media picker/rasterizer after verifying ownership, user selection,
    // successful complete decode, and rights/provenance. No model-supplied path, URL, or metadata claims.
    static Visual selectedLocalPng(Kind kind, byte[] normalizedPng,int width,int height,String caption,String source,String author,String license) {
        return new Visual(kind,normalizedPng,width,height,caption,source,author,license);
    }
    static ReportVisualDraft prepare(List<Visual> input) {
        if(input==null||input.isEmpty()||input.size()>MAX_IMAGES) throw new IllegalArgumentException("visual count");
        List<Visual> copy=new ArrayList<>();int total=0;
        for(Visual visual:input) {
            if(visual==null||(total+=visual.size())>MAX_TOTAL) throw new IllegalArgumentException("visual budget");
            copy.add(visual);
        }
        return new ReportVisualDraft(Collections.unmodifiableList(copy));
    }
    List<Visual> preview() { return visuals; }
    private static String label(String s) {
        if(s==null||s.trim().isEmpty()||s.length()>300) throw new IllegalArgumentException("missing provenance");
        for(int i=0;i<s.length();i++) if(Character.isISOControl(s.charAt(i))) throw new IllegalArgumentException("control in label");
        return s;
    }
    private static boolean isPngHeader(byte[] b,int w,int h) {
        byte[] signature={(byte)137,80,78,71,13,10,26,10};
        for(int i=0;i<8;i++) if(b[i]!=signature[i])return false;
        return readInt(b,8)==13 && readInt(b,12)==0x49484452 && readInt(b,16)==w && readInt(b,20)==h;
    }
    private static int readInt(byte[] b,int i) {
        return ((b[i]&255)<<24)|((b[i+1]&255)<<16)|((b[i+2]&255)<<8)|(b[i+3]&255);
    }
    private static String hash(byte[] b) {
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder hex=new StringBuilder();for(byte v:digest)hex.append(Character.forDigit((v>>>4)&15,16)).append(Character.forDigit(v&15,16));
            return hex.toString();
        }catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
}
