import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import salve.core.scene.ObjectLabModel;
import salve.core.scene.ObjectLab;
import salve.core.scene.ObjectLabActionModel;

/** Exports request-specific application grammars, never hand-written approximations. */
public final class ObjectLabGrammarCases {
    private final Path dir;
    private final StringBuilder manifest=new StringBuilder();
    private ObjectLabGrammarCases(Path dir){this.dir=dir;}
    private void write(String name,String value)throws Exception{
        Files.write(dir.resolve(name),value.getBytes(StandardCharsets.UTF_8));
    }
    private void grammar(String name,String request)throws Exception{
        String grammar=ObjectLabModel.grammar(ObjectLabModel.request(request));
        if(grammar.isEmpty()||grammar.length()>4096)throw new AssertionError("Invalid grammar size");
        write(name+".gbnf",grammar);
    }
    private void sample(String grammar,String name,String text,boolean valid)throws Exception{
        write(name+".txt",text);manifest.append(grammar).append(".gbnf\t").append(name).append(".txt\t").append(valid).append('\n');
    }
    private void run()throws Exception{
        String single="Laboratorio de objetos: 1 círculo.";
        grammar("single",single);
        String one="LAB1\nO A CIRCLE - BLUE 500 500 0 70 ON";
        if(ObjectLabModel.propose(single,()->true,p->one)==null)throw new AssertionError("Valid single rejected");
        sample("single","single_valid",one,true);
        sample("single","single_wide",one.replace("500 500","9999 500"),false);
        sample("single","single_zero",one.replace("0 70","0 0"),false);
        sample("single","single_wrong_type",one.replace("CIRCLE","RECT"),false);
        String three="Laboratorio de objetos: 1 círculo, 1 rectángulo y 1 triángulo.";
        grammar("three",three);
        String scene="LAB1\nO A_BOLA CIRCLE - BLUE 230 250 0 70 ON\nO B_CAJA RECT - WHITE 750 260 30 90 ON\nO C_TRI TRIANGLE - RED 260 760 -15 80 ON";
        String rule=scene+"\nON TAP A_BOLA MOVE B_CAJA 710 350";
        if(ObjectLabModel.propose(three,()->true,p->rule)==null)throw new AssertionError("Valid three rejected");
        sample("three","three_valid",scene,true);
        sample("three","three_valid_rule",rule,true);
        sample("three","three_wrong_prefix",scene.replace("B_CAJA","A_CAJA"),false);
        sample("three","three_wrong_region",scene.replace("750 260","230 260"),false);
        sample("three","three_missing",scene.substring(0,scene.lastIndexOf('\n')),false);
        String eight="Laboratorio de objetos: 4 círculos, 2 rectángulos y 2 triángulos";
        grammar("eight",eight);
        String max="LAB1\nO A CIRCLE - BLUE 170 170 0 50 ON\nO B CIRCLE - WHITE 500 170 0 50 ON\nO C CIRCLE - RED 830 170 0 50 ON\nO D CIRCLE - GREEN 170 500 0 50 ON\nO E RECT - GRAY 500 500 0 50 ON\nO F RECT - WHITE 830 500 0 50 ON\nO G TRIANGLE - YELLOW 170 830 0 50 ON\nO H TRIANGLE - BLUE 500 830 0 50 ON";
        if(ObjectLabModel.propose(eight,()->true,p->max)==null)throw new AssertionError("Valid eight rejected");
        sample("eight","eight_valid",max,true);
        sample("eight","eight_over_scale",max.replace("0 50 ON","0 200 ON"),false);
        String natural="Crea una escena con un círculo rojo y un cuadrado azul.";
        String colored="LAB1\nO A_BALL CIRCLE - RED 250 250 0 70 ON\nO B_BOX RECT - BLUE 750 700 0 80 ON";
        final String[] coloredGrammar=new String[1];
        ObjectLabModel.Attempt candidate=ObjectLabModel.proposeDiagnostic(natural,()->true,(p,g)->{
            coloredGrammar[0]=g;return salve.core.scene.CoverScene.ModelOutput.text(colored);});
        if(candidate.spec==null||coloredGrammar[0]==null)throw new AssertionError("Natural colored scene rejected");
        write("colored.gbnf",coloredGrammar[0]);
        sample("colored","colored_valid",colored,true);
        sample("colored","colored_wrong_circle",colored.replace("CIRCLE - RED","CIRCLE - GREEN"),false);
        sample("colored","colored_wrong_square",colored.replace("RECT - BLUE","RECT - WHITE"),false);
        ObjectLab.Engine live=new ObjectLab.Engine(ObjectLab.Spec.parse(
            "LAB1\nO BALL CIRCLE - BLUE 250 250 0 70 ON\nO BOX RECT - WHITE 600 250 0 80 ON",java.util.Collections.emptyList()),()->true);
        ObjectLabActionModel.Prepared move=ObjectLabActionModel.prepare("mueve el círculo a la derecha",live.state(),null).prepared;
        if(move==null)throw new AssertionError("Natural MOVE rejected");
        write("move.gbnf",move.grammar());
        sample("move","move_valid","ACT1 MOVE BALL 400 250",true);
        sample("move","move_wrong_target","ACT1 MOVE BOX 400 250",false);
        sample("move","move_wrong_direction","ACT1 MOVE BALL 200 250",false);
        sample("move","move_wrong_axis","ACT1 MOVE BALL 400 300",false);
        ObjectLabActionModel.Prepared rotate=ObjectLabActionModel.prepare("gira el círculo 45 grados",live.state(),null).prepared;
        if(rotate==null)throw new AssertionError("Natural ROTATE rejected");
        write("rotate.gbnf",rotate.grammar());
        sample("rotate","rotate_valid","ACT1 ROTATE BALL 45",true);
        sample("rotate","rotate_wrong_angle","ACT1 ROTATE BALL 90",false);
        ObjectLabActionModel.Prepared grow=ObjectLabActionModel.prepare("agranda el círculo",live.state(),null).prepared;
        if(grow==null)throw new AssertionError("Natural SCALE rejected");
        write("grow.gbnf",grow.grammar());
        sample("grow","grow_valid","ACT1 SCALE BALL 100",true);
        sample("grow","grow_wrong_direction","ACT1 SCALE BALL 40",false);
        live.close();
        write("manifest.txt",manifest.toString());
    }
    public static void main(String[] args)throws Exception{new ObjectLabGrammarCases(Paths.get(args[0])).run();}
}
