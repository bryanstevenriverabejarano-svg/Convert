package salve.avatar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static salve.avatar.AvatarGrowthTimeline.Stage;

/** Reviewed local concept gallery; it cannot select a live body or write the biography. */
public final class AvatarGrowthCatalog {
    private AvatarGrowthCatalog() {}
    public static final class Entry {
        public final Stage stage;
        public final String label, milestone, asset;
        private Entry(Stage stage,String label,String milestone,String name) {
            this.stage=stage;this.label=label;this.milestone=milestone;asset=stage==Stage.ADULT?AvatarSleepPreviewSequence.ADULT_REFERENCE:"avatar/growth/"+name+".webp";
        }
    }
    private static final List<Entry> ENTRIES;
    static {
        List<Entry> e=new ArrayList<>();
        e.add(new Entry(Stage.INFANT,"Bebé","Primeras 12 horas","infant"));
        e.add(new Entry(Stage.CHILD,"Niña","Desde 12 horas","child"));
        e.add(new Entry(Stage.TEEN,"Adolescente","Desde 7 días","teen"));
        e.add(new Entry(Stage.ADULT,"Adulta · Guía de Babel","Desde 30 días","adult"));
        e.add(new Entry(Stage.MATURE_ADULT,"Adulta madura · Mecha","Desde 120 días","mature"));
        ENTRIES=Collections.unmodifiableList(e);
    }
    public static List<Entry> entries(){return ENTRIES;}
    public static Entry find(Stage stage){
        for(Entry entry:ENTRIES)if(entry.stage==stage)return entry;
        return null;
    }
}
