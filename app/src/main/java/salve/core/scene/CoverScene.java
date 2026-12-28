package salve.core.scene;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In-memory typed scene: no code, URLs, resources, arbitrary strings, or persistent state. */
public final class CoverScene {
    private static final Pattern COMMAND=Pattern.compile("(?iu)^escena interactiva\\s*:\\s*([2-6])\\s+vasos\\s*,\\s*(canica|manzana)(?:\\s*,\\s*([1-8])\\s+intercambios)?\\s*\\.?$");
    private static final Pattern SPEC=Pattern.compile("^SCENE1 ITEM=(MARBLE|APPLE) X=([0-9]{1,2}(?:,[0-9]{1,2}){1,5}) HIDDEN=([1-6]) SWAPS=([1-6]-[1-6](?:,[1-6]-[1-6]){0,7})$");
    public enum Item { MARBLE, APPLE }
    public enum Phase { SHOW, SHUFFLING, GUESS, REVEALED, CLOSED }
    public static boolean requested(String input) {
        return input!=null && input.trim().toLowerCase(Locale.ROOT).matches("(?s)^escena interactiva\\s*:.*");
    }
    public static final class Request {
        public final int count, swaps;
        public final Item item;
        private Request(int count,Item item,int swaps){this.count=count;this.item=item;this.swaps=swaps;}
    }
    public static Request request(String input) {
        if(input==null||input.length()>120)return null;
        Matcher m=COMMAND.matcher(input.trim());
        if(!m.matches())return null;
        return new Request(Integer.parseInt(m.group(1)),m.group(2).equalsIgnoreCase("canica")?Item.MARBLE:Item.APPLE,m.group(3)==null?3:Integer.parseInt(m.group(3)));
    }
    public static final class Swap {
        public final int firstSlot, secondSlot;
        private Swap(int a,int b){firstSlot=a;secondSlot=b;}
    }
    private static final class Move {
        final int firstId,secondId;
        Move(int a,int b){firstId=a;secondId=b;}
    }
    public static final class Spec {
        public final Item item;
        private final int[] positions;
        private final int hiddenId;
        private final List<Move> swaps;
        private Spec(Item item,int[] positions,int hiddenId,List<Move> swaps){
            this.item=item;this.positions=positions.clone();this.hiddenId=hiddenId;
            this.swaps=Collections.unmodifiableList(new ArrayList<>(swaps));
        }
        public int count(){return positions.length;}
        public int x(int slot){return positions[slot];}
        public int steps(){return swaps.size();}
        /** Strict round trip for tests/model transport. Do not expose this string to the chat or save it. */
        public String encode(){
            StringBuilder b=new StringBuilder("SCENE1 ITEM=").append(item).append(" X=");
            for(int i=0;i<positions.length;i++){if(i>0)b.append(',');b.append(positions[i]);}
            b.append(" HIDDEN=").append(hiddenId+1).append(" SWAPS=");
            for(int i=0;i<swaps.size();i++){if(i>0)b.append(',');Move s=swaps.get(i);b.append(s.firstId+1).append('-').append(s.secondId+1);}
            return b.toString();
        }
    }
    public static Spec parse(String raw,Request wanted){
        if(raw==null||raw.length()>180||wanted==null)return null;
        Matcher m=SPEC.matcher(raw.trim());
        if(!m.matches()||!m.group(1).equals(wanted.item.name()))return null;
        String[] x=m.group(2).split(","), moves=m.group(4).split(",");
        if(x.length!=wanted.count||moves.length!=wanted.swaps)return null;
        int[] positions=new int[x.length];
        for(int i=0;i<x.length;i++){
            int p=Integer.parseInt(x[i]);
            if(p<9||p>91||(i>0&&p-positions[i-1]<15))return null;
            positions[i]=p;
        }
        int hidden=Integer.parseInt(m.group(3))-1;if(hidden>=x.length)return null;
        List<Move> swaps=new ArrayList<>();int[] order=new int[x.length];for(int i=0;i<order.length;i++)order[i]=i;
        for(String move:moves){
            int a=move.charAt(0)-'1',b=move.charAt(2)-'1';
            if(a==b||a<0||b<0||a>=x.length||b>=x.length)return null;
            swaps.add(new Move(a,b));
            int first=slotOf(order,a),second=slotOf(order,b);order[first]=b;order[second]=a;
        }
        // A meaningful hidden-object exercise must move the covered item at least once.
        if(slotOf(order,hidden)==hidden)return null;
        return new Spec(wanted.item,positions,hidden,swaps);
    }
    public static Spec propose(String input,BooleanSupplier current,Function<String,String> resident){
        Request r=request(input);if(r==null||!current.getAsBoolean())return null;
        // Only the parsed enum and bounded integers enter the model, never raw user text.
        String prompt="Diseña un minijuego geométrico temporal. Devuelve SOLO una línea siguiendo este formato exacto: SCENE1 ITEM="+r.item+" X=20,50,80 HIDDEN=2 SWAPS=1-2,2-3,1-3. Usa exactamente "+r.count+" posiciones X enteras crecientes entre 9 y 91 separadas al menos 15, exactamente "+r.swaps+" intercambios entre identificadores permanentes de vasos distintos del 1 al "+r.count+", e identificador HIDDEN válido. Los intercambios identifican vasos, no posiciones. El objeto oculto debe acabar en un lugar distinto del inicial. Adapta el ejemplo a esos números. Sin HTML, explicaciones ni otros campos.";
        String raw=resident.apply(prompt);
        return current.getAsBoolean()?parse(raw,r):null;
    }
    private static int slotOf(int[] order,int id){for(int i=0;i<order.length;i++)if(order[i]==id)return i;return -1;}
    /** Mutable game state. Cover identity, not its position, owns the item. UI uses only public snapshots. */
    public static final class Game {
        private final Spec spec;
        private final int[] ordered;
        private Phase phase=Phase.SHOW;
        private int step, selected=-1;
        private Swap pending;
        public Game(Spec spec){if(spec==null)throw new IllegalArgumentException("Invalid scene");this.spec=spec;ordered=new int[spec.count()];for(int i=0;i<ordered.length;i++)ordered[i]=i;}
        public Phase phase(){return phase;}
        public int count(){return ordered.length;}
        public int x(int slot){return spec.x(slot);}
        public Item item(){return spec.item;}
        public int coverId(int slot){return ordered[slot];}
        public int selected(){return selected;}
        public boolean start(){if(phase!=Phase.SHOW)return false;phase=Phase.SHUFFLING;return true;}
        public Swap next(){
            if(phase!=Phase.SHUFFLING||step>=spec.steps())return null;
            if(pending==null){Move move=spec.swaps.get(step);pending=new Swap(slotOf(ordered,move.firstId),slotOf(ordered,move.secondId));}
            return pending;
        }
        public boolean completeSwap(Swap expected){
            if(expected==null||expected!=next())return false;
            int a=expected.firstSlot,b=expected.secondSlot,tmp=ordered[a];ordered[a]=ordered[b];ordered[b]=tmp;
            pending=null;if(++step==spec.steps())phase=Phase.GUESS;
            return true;
        }
        /** No outcome until the last move has completed; first valid tap wins. */
        public Boolean guess(int slot){
            if(phase!=Phase.GUESS||slot<0||slot>=count())return null;
            selected=slot;phase=Phase.REVEALED;return ordered[slot]==spec.hiddenId;
        }
        public int visibleItemSlot(){
            if(phase!=Phase.SHOW&&phase!=Phase.REVEALED)return -1;
            for(int i=0;i<ordered.length;i++)if(ordered[i]==spec.hiddenId)return i;
            return -1;
        }
        public void close(){phase=Phase.CLOSED;selected=-1;pending=null;}
    }
    private CoverScene(){}
}
