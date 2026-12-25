package salve.core.chess;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Data-only procedural evidence. A restored receipt never replays training. */
public final class ChessExperience {
    public static final int MAX_GAMES = 64, MAX_RECEIPT_BYTES = 8192, MAX_ARCHIVE_CHARS = 540000;
    public static final String REMOTE = "/Salve/mind/chess-games";
    private static final Pattern ID = Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    private static final Pattern PATH = Pattern.compile(REMOTE + "/[1-9][0-9]{0,15}-[a-f0-9-]{36}-[a-f0-9]{64}\\.json");
    private ChessExperience() {}

    public static final class Receipt {
        public final String id, saved;
        public final long at;
        public final int firstPly;
        private Receipt(String id, long at, int firstPly, String saved) {
            if (id == null || !ID.matcher(id).matches() || at <= 0 || at > System.currentTimeMillis() + 86_400_000L
                    || firstPly < 0 || firstPly > ChessGame.MAX_PLIES || saved == null
                    || saved.length() > 7200 || !saved.startsWith("SALVE-CHESS-1\n"))
                throw new IllegalArgumentException("Recibo de ajedrez inválido.");
            this.id=id; this.at=at; this.firstPly=firstPly; this.saved=saved;
        }
        public ChessGame replay() {
            ChessGame board=ChessGame.restore(saved);
            if (firstPly >= board.history().size()) throw new IllegalArgumentException("Sin jugadas observadas.");
            return board;
        }
        public String encode() {
            JsonObject o=new JsonObject(); o.addProperty("schema",1); o.addProperty("id",id);
            o.addProperty("at",at); o.addProperty("first",firstPly); o.addProperty("game",saved);
            return o.toString();
        }
        public String remotePath() { return REMOTE + "/" + at + "-" + id + "-" + digest(encode()) + ".json"; }
    }
    public static Receipt record(String id, long at, int first, ChessGame game) {
        if (game == null || first >= game.history().size())
            throw new IllegalArgumentException("Sin jugadas observadas.");
        return new Receipt(id,at,first,game.save());
    }
    private static long integer(JsonObject o,String key) {
        if (!o.get(key).isJsonPrimitive() || !o.getAsJsonPrimitive(key).isNumber()
                || !o.get(key).getAsString().matches("0|[1-9][0-9]{0,15}"))
            throw new IllegalArgumentException("Entero inválido.");
        return Long.parseLong(o.get(key).getAsString());
    }
    private static Receipt parse(JsonObject o) {
        if (o.size()!=5 || integer(o,"schema")!=1 || !o.getAsJsonPrimitive("id").isString()
                || !o.getAsJsonPrimitive("game").isString()) throw new IllegalArgumentException("Esquema inválido.");
        long first=integer(o,"first");
        if (first>ChessGame.MAX_PLIES) throw new IllegalArgumentException("Partida demasiado larga.");
        return new Receipt(o.get("id").getAsString(),integer(o,"at"),(int)first,o.get("game").getAsString());
    }
    /** Canonical hash binds the path to data; not a signature of a human player. */
    public static Receipt fromRemote(String raw,String path) {
        if (raw==null || raw.getBytes(StandardCharsets.UTF_8).length>MAX_RECEIPT_BYTES || !recognized(path))
            throw new IllegalArgumentException("Copia de partida inválida.");
        Receipt r=parse(JsonParser.parseString(raw).getAsJsonObject());
        if (!path.equals(r.remotePath())) throw new IllegalArgumentException("Huella de partida incorrecta.");
        r.replay();
        return r;
    }
    public static boolean recognized(String path) { return path!=null && PATH.matcher(path).matches(); }
    public static String digest(String value) {
        try {
            byte[] d=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder b=new StringBuilder();
            for(byte n:d) b.append(Character.forDigit((n>>>4)&15,16)).append(Character.forDigit(n&15,16));
            return b.toString();
        } catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public static final class Archive {
        private final List<Receipt> rows=new ArrayList<>();
        private final JsonArray rejected=new JsonArray();
        public int rejectedCount() { return rejected.size(); }
        public List<Receipt> recent() { return new ArrayList<>(rows); }
        public int size() { return rows.size(); }
        /** One immutable record per session; newer cloud copies cannot overwrite a session. */
        public boolean add(Receipt r) {
            r.replay();
            for(Receipt old:rows) if(old.id.equals(r.id)) {
                if (!old.encode().equals(r.encode())) {
                    com.google.gson.JsonElement conflict = JsonParser.parseString(r.encode());
                    if (!rejected.contains(conflict)) quarantine(conflict);
                }
                return false;
            }
            rows.add(r); rows.sort(Comparator.comparingLong((Receipt x)->x.at).thenComparing(x->x.id));
            while(rows.size()>MAX_GAMES) rows.remove(0);
            return rows.contains(r);
        }
        private void quarantine(com.google.gson.JsonElement row) {
            // Refuse the operation rather than discard evidence or encode an archive we cannot reload.
            if (rejected.size() >= MAX_GAMES) throw new IllegalArgumentException("Cuarentena de partidas llena.");
            rejected.add(row.deepCopy());
        }
        public String encode() {
            JsonArray a=new JsonArray(); for(Receipt r:rows) a.add(JsonParser.parseString(r.encode()));
            String encoded;
            if (rejected.isEmpty()) encoded = a.toString(); // preserve compatibility for healthy archives
            else {
                JsonObject envelope = new JsonObject(); envelope.add("games", a); envelope.add("rejected", rejected.deepCopy());
                encoded = envelope.toString();
            }
            if (encoded.length() > 2 * MAX_ARCHIVE_CHARS)
                throw new IllegalArgumentException("Archivo demasiado grande.");
            return encoded;
        }
        public static Archive decode(String raw) {
            Archive a=new Archive();
            if(raw==null) return a;
            if(raw.length()>2 * MAX_ARCHIVE_CHARS) throw new IllegalArgumentException("Archivo demasiado grande.");
            com.google.gson.JsonElement parsed = JsonParser.parseString(raw);
            JsonArray rows = parsed.isJsonArray() ? parsed.getAsJsonArray() : parsed.getAsJsonObject().getAsJsonArray("games");
            if (rows == null || rows.size() > MAX_GAMES) throw new IllegalArgumentException("Demasiadas partidas.");
            if (parsed.isJsonObject()) {
                JsonArray held = parsed.getAsJsonObject().getAsJsonArray("rejected");
                if (held != null) {
                    if (held.size() > MAX_GAMES) throw new IllegalArgumentException("Demasiados registros aislados.");
                    for (com.google.gson.JsonElement row : held) a.rejected.add(row.deepCopy());
                }
            }
            for (com.google.gson.JsonElement row : rows) {
                try { a.add(parse(row.getAsJsonObject())); }
                catch (RuntimeException invalid) { a.quarantine(row); }
            }
            return a;
        }
        public Memory memory() {
            int from=Math.max(0,rows.size()-8);
            Memory result = new Memory(rows.subList(from,rows.size()),rows.size());
            result.report.rejected = rejectedCount();
            return result;
        }
        public Report report() { return memory().report; }
    }

    /** Testable hypothesis, never an inferred personal fact or a strategy adopted by itself. */
    public static final class Report {
        public int archived, analyzed, wins, defeats, unfinished, draws, exposed, exposedLost, other, otherLost, rejected;
        public String evidence;
        private String finding;
        private Report(int archived) { this.archived=archived; }
        public boolean hypothesis() {
            return analyzed>=2 && finding!=null;
        }
        public String text() {
            return "Partidas archivadas: "+archived+"; analicé las últimas "+analyzed
                    +". Victorias "+wins+", derrotas "+defeats+", tablas "+draws+", inconclusas "+unfinished
                    +".\nPiezas no-rey movidas a casillas atacadas geométricamente y capturadas en la respuesta real: "
                    +exposedLost+"/"+exposed+". Otras: "+otherLost+"/"+other+"."
                    +(rejected > 0 ? "\nRegistros aislados por integridad: " + rejected + "." : "")
                    +(hypothesis() ? "\nPatrón observado (asociación, no causalidad): "+finding
                        +". Hipótesis: algún método de razonamiento puede ayudar a evitar errores en otros problemas."
                        +" El laboratorio debe descubrir cuál y contrastarlo." : "\nAún no hay evidencia suficiente de ese patrón para proponer su transferencia.");
        }
    }
    public static final class Recall {
        public final int examples, losses;
        public final double score;
        public final String reply;
        private Recall(int examples,int losses,double score,String reply) {
            this.examples=examples; this.losses=losses; this.score=score; this.reply=reply;
        }
        public String explanation() {
            if(examples<2) return "Sin recuerdos suficientemente similares para esta jugada.";
            return "Recuerdo "+examples+" jugadas parecidas; perdí la pieza en "+losses
                    + "." + (reply==null ? "" : " Una respuesta anterior posible fue "+reply+". No sé si la repetirás.");
        }
    }
    private static final class Observation {
        final int[] context; final String reply, game; final int reward; final boolean lost;
        Observation(int[] context,String reply,int reward,boolean lost,String game) {
            this.context=context; this.reply=reply; this.reward=reward; this.lost=lost; this.game=game;
        }
    }
    public static final class Memory {
        private final List<Observation> observations = new ArrayList<>();
        public final Report report;
        private Memory(List<Receipt> rows,int total) { report=analyze(rows,total,observations); }
        // Similarity is a retrieval key, not predefined tactical instruction or search.
        private boolean similar(int[] a,int[] b) {
            return a[0]==b[0] && a[2]==b[2] && a[3]==b[3] && a[6]==b[6]
                    && distance(a[1]-6,b[1]-6)<=2 && Math.abs(a[4]-b[4])<=1 && Math.abs(a[5]-b[5])<=1;
        }
        private int distance(int a,int b) { return Math.abs(a%8-b%8)+Math.abs(a/8-b/8); }
        public Recall recall(ChessGame before,String move,boolean explain) {
            int[] context=ChessLearning.features(before,move);
            int n=0, lost=0, reward=0;
            java.util.Map<String,Integer> replies=new java.util.TreeMap<>();
            for(Observation o:observations) if(similar(context,o.context)) {
                n++; if(o.lost) lost++; reward+=o.reward;
                if(explain) replies.put(o.reply,replies.getOrDefault(o.reply,0)+1);
            }
            String best=null; int bestCount=1;
            if(explain && n>=2) {
                List<String> legal=before.candidate(move).legalMoves();
                for(java.util.Map.Entry<String,Integer> e:replies.entrySet())
                    if(e.getValue()>bestCount && legal.contains(e.getKey())) {
                        best=e.getKey(); bestCount=e.getValue();
                    }
            }
            // No evidence means no bias; an observed average informs but never forces a move.
            return new Recall(n,lost,n<2?0:0.4*reward/n,best);
        }
    }
    private static Report analyze(List<Receipt> rows,int total,List<Observation> observations) {
        Report r=new Report(total); StringBuilder source=new StringBuilder();
        for(Receipt receipt:rows) {
            ChessGame finalBoard=receipt.replay(); List<String> moves=finalBoard.history();
            String result=finalBoard.result();
            if(result.isEmpty()) r.unfinished++;
            else if(result.contains("Gana Salve")) r.wins++;
            else if(result.contains("Ganas tú")) r.defeats++;
            else if(result.startsWith("Tablas")) r.draws++;
            else r.unfinished++;
            r.analyzed++; source.append(digest(receipt.encode())).append('\n');
            ChessGame board=ChessGame.start();
            int target=-1, ownCapture=0; char piece='.'; boolean exposed=false;
            int[] context=null;
            for(int i=0;i<moves.size();i++) {
                String move=moves.get(i);
                boolean white=board.whiteToMove();
                ChessGame before=board;
                board=board.play(move);
                if(white) {
                    if(target>=0) {
                        boolean lost=board.piece(target)!=piece;
                        if(exposed) { r.exposed++; if(lost) r.exposedLost++; }
                        else { r.other++; if(lost) r.otherLost++; }
                        observations.add(new Observation(context,move,ownCapture-(count(before,false)-count(board,false)),lost,receipt.id));
                        if(observations.size()>128) observations.remove(0);
                    }
                    target=-1;
                } else if(i>=receipt.firstPly) {
                    int to=ChessGame.square(move.substring(2,4)); char moved=board.piece(to);
                    if(moved!='k') {
                        target=to; piece=moved; exposed=board.attacked(to,true);
                        context=ChessLearning.features(before,move);
                        ownCapture=count(before,true)-count(board,true);
                    }
                }
            }
        }
        r.evidence=digest(source.toString());
        r.finding=discover(observations);
        return r;
    }
    /** Discover a supported split instead of prescribing a specific tactic. */
    private static String discover(List<Observation> rows) {
        String[] names={"tipo de pieza","casilla de destino","tipo y exposición al mover",
                "tipo de captura","número de piezas negras atacadas","número de piezas blancas atacadas","tipo y exposición previa"};
        String finding=null; double strongest=0;
        int allLost=0;
        for(Observation row:rows) if(row.lost) allLost++;
        for(int feature=0;feature<names.length;feature++) {
            java.util.Map<Integer,int[]> groups=new java.util.TreeMap<>();
            for(Observation row:rows) {
                int[] tally=groups.computeIfAbsent(row.context[feature],k->new int[2]);
                tally[0]++; if(row.lost) tally[1]++;
            }
            for(java.util.Map.Entry<Integer,int[]> entry:groups.entrySet()) {
                int n=entry.getValue()[0], lost=entry.getValue()[1], other=rows.size()-n, otherLost=allLost-lost;
                if(n<3 || other<3 || lost<2) continue;
                java.util.Set<String> supporting = new java.util.HashSet<>(), controls = new java.util.HashSet<>();
                for (Observation row : rows) {
                    if (row.context[feature] == entry.getKey() && row.lost) supporting.add(row.game);
                    else if (row.context[feature] != entry.getKey()) controls.add(row.game);
                }
                if (supporting.size() < 2 || controls.size() < 2) continue;
                double gap=(double)lost/n-(double)otherLost/other;
                if(gap>strongest && gap>=0.25) {
                    strongest=gap;
                    finding=names[feature]+" ("+describeFeature(feature,entry.getKey())+"), "+lost+"/"+n
                            +" piezas perdidas frente a "+otherLost+"/"+other+" en los otros casos de la muestra";
                }
            }
        }
        return finding;
    }
    private static String describeFeature(int feature,int value) {
        String[] pieces={"peón","caballo","alfil","torre","dama","rey"};
        switch(feature) {
            case 0: return pieces[value];
            case 1: return ChessGame.name(value-6);
            case 2: return pieces[(value-70)/2]+((value-70)%2==1?" atacado":" no atacado");
            case 3: return value==82?"sin captura":pieces[value-83];
            case 4: return Integer.toString(value-89);
            case 5: return Integer.toString(value-95);
            case 6: return pieces[(value-101)/2]+((value-101)%2==1?" atacado antes":" no atacado antes");
            default: return "?";
        }
    }

    private static int count(ChessGame game,boolean white) {
        int n=0;
        for(int i=0;i<64;i++) if(game.piece(i)!='.' && Character.isUpperCase(game.piece(i))==white) n++;
        return n;
    }
    public static List<String> newestPaths(List<String> paths) {
        List<String> valid=new ArrayList<>();
        if(paths==null || paths.size()>4096) return valid;
        for(String p:paths) if(recognized(p)) valid.add(p);
        valid.sort((a,b)->Long.compare(timestamp(b),timestamp(a)));
        return valid;
    }
    private static long timestamp(String p) {
        return Long.parseLong(p.substring(REMOTE.length()+1,p.indexOf('-',REMOTE.length()+1)));
    }
}
